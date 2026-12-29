package com.noir.lynx.feature.system.ui

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxSnackbar
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.system.data.DiagnosticZipResult
import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
import com.noir.lynx.feature.system.model.AndroidCrashIncident
import com.noir.lynx.feature.system.model.CollectorStatus
import com.noir.lynx.feature.system.model.CrashFilterCategory
import com.noir.lynx.feature.system.model.DeviceExportSummary
import com.noir.lynx.feature.system.model.DmesgEntry
import com.noir.lynx.feature.system.model.ForensicHubTab
import com.noir.lynx.feature.system.model.ForensicSummarySnapshot
import com.noir.lynx.feature.system.model.KernelHealthBundle
import com.noir.lynx.feature.system.model.KernelSubTab
import com.noir.lynx.feature.system.model.LogcatBuffer
import com.noir.lynx.feature.system.model.LogcatEntry
import com.noir.lynx.feature.system.model.LogcatLevel
import com.noir.lynx.feature.system.model.LynxLogSource
import com.noir.lynx.feature.system.model.SavedLogFile
import com.noir.lynx.feature.system.model.TimelineEvent
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.LynxViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

private fun bi(isEn: Boolean, id: String, en: String): String = if (isEn) en else id

private fun formatDurationLabel(sec: Int, isEn: Boolean): String {
    if (sec <= 0) return bi(isEn, "Tanpa batas", "Unlimited")
    val m = sec / 60
    val s = sec % 60
    return when {
        m > 0 && s == 0 -> "$m ${bi(isEn, "mnt", "m")}"
        m > 0 -> "$m ${bi(isEn, "mnt", "m")} $s ${bi(isEn, "dtk", "s")}"
        else -> "$sec ${bi(isEn, "dtk", "s")}"
    }
}

private fun formatBytesCompact(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

/**
 * LogDiagnosticsSubscreen — Pusat log & forensik (4 balanced tabs + Pro Logcat).
 *
 * Implements the approved UX with:
 * - 4 tabs: Ringkasan | Crash & ANR | Logcat | Kernel & Lynx
 * - guardParentPagerSwipe() on every horizontal chip strip & horizontally scrollable log pane
 * - Real app icons via AppIconImage on Crash/ANR rows & Logcat app filter chips
 * - Full-screen overlays via LynxFullScreenOverlay for Export, Save Logcat, Crash detail & Logcat detail
 * - Compact modal sheets via LynxModalBottomSheet for Guide & Live recording setup
 * - Full dark/light Material 3 contrast for every monospace log severity
 * - Strict screen-scoped polling (stops cleanly in DisposableEffect.onDispose)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogDiagnosticsSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isEn = remember(context, configuration) { AppLocale.isEnglish(context) }
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    val clipboard = LocalClipboard.current
    val snackbar = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()

    val tabs = remember { ForensicHubTab.entries }
    var activeTabIndex by rememberSaveable { mutableIntStateOf(ForensicHubTab.SUMMARY.index) }
    var kernelSubTabKey by rememberSaveable { mutableStateOf(KernelSubTab.DMESG.key) }

    // Tab 1: Summary state
    var summarySnapshot by remember { mutableStateOf<ForensicSummarySnapshot?>(null) }
    var summaryLoading by remember { mutableStateOf(false) }
    var showProbeList by rememberSaveable { mutableStateOf(false) }
    var showRawPanic by rememberSaveable { mutableStateOf(false) }

    // Tab 2: Crash & ANR state
    var crashIncidents by remember { mutableStateOf<List<AndroidCrashIncident>>(emptyList()) }
    var crashLoading by remember { mutableStateOf(false) }
    var crashLoadedOnce by remember { mutableStateOf(false) }
    var crashFilterKey by rememberSaveable { mutableStateOf(CrashFilterCategory.ALL.key) }
    var selectedIncident by remember { mutableStateOf<AndroidCrashIncident?>(null) }
    var selectedTimeline by remember { mutableStateOf<List<TimelineEvent>>(emptyList()) }
    var timelineLoading by remember { mutableStateOf(false) }

    // Tab 3: Logcat state
    var logcatEntries by remember { mutableStateOf<List<LogcatEntry>>(emptyList()) }
    var logcatLoading by remember { mutableStateOf(false) }
    var logcatLoadedOnce by remember { mutableStateOf(false) }
    var logcatLive by remember { mutableStateOf(false) }
    var logcatQuery by rememberSaveable { mutableStateOf("") }
    var logcatExclude by rememberSaveable { mutableStateOf("") }
    var logcatBufferKey by rememberSaveable { mutableStateOf(LogcatBuffer.ALL.key) }
    var logcatLevelLetter by rememberSaveable { mutableStateOf(LogcatLevel.V.letter) }
    var logcatAppFilter by rememberSaveable { mutableStateOf("ALL") }
    var logcatShowAdv by rememberSaveable { mutableStateOf(false) }
    var logcatOnlyPins by rememberSaveable { mutableStateOf(false) }
    var logcatWrap by rememberSaveable { mutableStateOf(true) }
    var logcatPinnedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedLogcatEntry by remember { mutableStateOf<LogcatEntry?>(null) }

    // Tab 4: Kernel & Lynx state
    var dmesgEntries by remember { mutableStateOf<List<DmesgEntry>>(emptyList()) }
    var dmesgLoading by remember { mutableStateOf(false) }
    var dmesgLoadedOnce by remember { mutableStateOf(false) }
    var dmesgLive by remember { mutableStateOf(false) }
    var dmesgQuery by rememberSaveable { mutableStateOf("") }
    var dmesgQueryIsRegex by rememberSaveable { mutableStateOf(false) }
    var dmesgWallClock by rememberSaveable { mutableStateOf(true) }

    var kernelHealth by remember { mutableStateOf<KernelHealthBundle?>(null) }
    var healthLoading by remember { mutableStateOf(false) }
    var healthLoadedOnce by remember { mutableStateOf(false) }

    var lynxSources by remember { mutableStateOf<List<LynxLogSource>>(emptyList()) }
    var selectedLynxPath by rememberSaveable { mutableStateOf("") }
    var lynxLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var lynxFilter by rememberSaveable { mutableStateOf("ALL") }
    var lynxLoading by remember { mutableStateOf(false) }
    var lynxLoadedOnce by remember { mutableStateOf(false) }

    // Modals & Overlays
    var showGuideSheet by remember { mutableStateOf(false) }
    var showLiveRecSheet by remember { mutableStateOf(false) }
    var showExportOverlay by remember { mutableStateOf(false) }
    var showSaveLogcatOverlay by remember { mutableStateOf(false) }

    // Live recording settings (persists in repository while active)
    val liveRec by LogDiagnosticsRepository.liveRecordingState.collectAsState()
    var recModeKey by rememberSaveable { mutableStateOf("120") }
    var recCustomVal by rememberSaveable { mutableStateOf("90") }
    var recCustomUnit by rememberSaveable { mutableStateOf("s") }

    // Export overlay state
    var exportDevSummary by remember { mutableStateOf<DeviceExportSummary?>(null) }
    var exportInProgress by remember { mutableStateOf(false) }
    var exportFraction by remember { mutableStateOf(0f) }
    var exportStatusLabel by remember { mutableStateOf("") }
    var exportResult by remember { mutableStateOf<DiagnosticZipResult?>(null) }
    var exportFailed by remember { mutableStateOf(false) }

    // Save Logcat overlay state
    var savedFiles by remember { mutableStateOf<List<SavedLogFile>>(emptyList()) }
    var isSavingLogcat by remember { mutableStateOf(false) }
    var saveFallbackNotice by remember { mutableStateOf<String?>(null) }

    fun toast(msg: String) {
        scope.launch { snackbar?.showSnackbar(msg) }
    }

    fun copyText(text: String, msg: String) {
        if (text.isBlank()) {
            toast(bi(isEn, "Belum ada log untuk disalin", "No logs available to copy"))
            return
        }
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("lynx_logs", text)))
            toast(msg)
        }
    }

    fun refreshSummary() {
        scope.launch {
            summaryLoading = true
            summarySnapshot = LogDiagnosticsRepository.collectSummarySnapshot(context)
            summaryLoading = false
        }
    }

    fun refreshCrashes() {
        scope.launch {
            crashLoading = true
            crashIncidents = LogDiagnosticsRepository.readAndroidCrashes()
            crashLoadedOnce = true
            crashLoading = false
        }
    }

    fun refreshLogcat() {
        scope.launch {
            logcatLoading = true
            logcatEntries = LogDiagnosticsRepository.readLogcatSnapshot(
                bufferKey = logcatBufferKey,
                minLevelLetter = logcatLevelLetter,
                limit = 450
            )
            logcatLoadedOnce = true
            logcatLoading = false
        }
    }

    fun refreshDmesg(query: String = dmesgQuery, isRegex: Boolean = dmesgQueryIsRegex, wall: Boolean = dmesgWallClock) {
        scope.launch {
            dmesgLoading = true
            dmesgEntries = LogDiagnosticsRepository.readDmesgEntries(
                filter = query,
                isRegex = isRegex,
                limit = 350,
                wallClock = wall
            )
            dmesgLoadedOnce = true
            dmesgLoading = false
        }
    }

    fun refreshKernelHealth() {
        scope.launch {
            healthLoading = true
            kernelHealth = LogDiagnosticsRepository.collectKernelHealthBundle()
            healthLoadedOnce = true
            healthLoading = false
        }
    }

    fun refreshLynxLogs(targetPath: String = selectedLynxPath, filter: String = lynxFilter) {
        scope.launch {
            lynxLoading = true
            val sources = if (lynxSources.isEmpty()) LogDiagnosticsRepository.listLynxLogSources() else lynxSources
            lynxSources = sources
            val resolvedPath = targetPath.ifBlank {
                sources.firstOrNull { it.exists }?.path ?: sources.firstOrNull()?.path.orEmpty()
            }
            selectedLynxPath = resolvedPath
            lynxLines = if (resolvedPath.isNotBlank()) {
                LogDiagnosticsRepository.readLynxLogFile(resolvedPath, filter = filter, tailLines = 400)
            } else emptyList()
            lynxLoadedOnce = true
            lynxLoading = false
        }
    }

    // Load summary only when entering Logs screen
    LaunchedEffect(Unit) {
        refreshSummary()
    }

    // Lazy-load each tab when selected
    LaunchedEffect(activeTabIndex, kernelSubTabKey) {
        // Auto-pause live streams when switching away from their tab
        if (activeTabIndex != ForensicHubTab.LOGCAT.index && logcatLive) {
            logcatLive = false
        }
        if (!(activeTabIndex == ForensicHubTab.KERNEL.index && kernelSubTabKey == KernelSubTab.DMESG.key) && dmesgLive) {
            dmesgLive = false
        }
        when (activeTabIndex) {
            ForensicHubTab.CRASH.index -> if (!crashLoadedOnce && !crashLoading) refreshCrashes()
            ForensicHubTab.LOGCAT.index -> if (!logcatLoadedOnce && !logcatLoading) refreshLogcat()
            ForensicHubTab.KERNEL.index -> when (kernelSubTabKey) {
                KernelSubTab.DMESG.key -> if (!dmesgLoadedOnce && !dmesgLoading) refreshDmesg()
                KernelSubTab.SELINUX_LMK.key, KernelSubTab.HARDWARE.key -> if (!healthLoadedOnce && !healthLoading) refreshKernelHealth()
                KernelSubTab.LYNX_ENGINE.key -> if (!lynxLoadedOnce && !lynxLoading) refreshLynxLogs()
            }
        }
    }

    // Bounded live streaming for Logcat (ONLY while active on Logcat tab)
    LaunchedEffect(logcatLive, activeTabIndex, logcatBufferKey, logcatLevelLetter) {
        if (!logcatLive || activeTabIndex != ForensicHubTab.LOGCAT.index) return@LaunchedEffect
        var lastRaw = logcatEntries.lastOrNull()?.rawLine.orEmpty()
        while (isActive) {
            val chunk = LogDiagnosticsRepository.readLogcatSnapshot(
                bufferKey = logcatBufferKey,
                minLevelLetter = logcatLevelLetter,
                limit = 160
            )
            val newItems = if (lastRaw.isEmpty()) {
                chunk
            } else {
                val idx = chunk.indexOfLast { it.rawLine == lastRaw }
                if (idx >= 0) chunk.drop(idx + 1) else chunk.takeLast(30)
            }
            if (chunk.isNotEmpty()) lastRaw = chunk.last().rawLine
            if (newItems.isNotEmpty()) {
                logcatEntries = (logcatEntries + newItems).takeLast(700)
            }
            delay(1400L)
        }
    }

    // Bounded live streaming for Dmesg (ONLY while active on Kernel -> Dmesg)
    LaunchedEffect(dmesgLive, activeTabIndex, kernelSubTabKey, dmesgQuery, dmesgQueryIsRegex, dmesgWallClock) {
        if (!dmesgLive || activeTabIndex != ForensicHubTab.KERNEL.index || kernelSubTabKey != KernelSubTab.DMESG.key) {
            return@LaunchedEffect
        }
        while (isActive) {
            dmesgEntries = LogDiagnosticsRepository.readDmesgEntries(
                filter = dmesgQuery,
                isRegex = dmesgQueryIsRegex,
                limit = 350,
                wallClock = dmesgWallClock
            )
            delay(2000L)
        }
    }

    // Stop live UI streams immediately when leaving the screen
    DisposableEffect(Unit) {
        onDispose {
            logcatLive = false
            dmesgLive = false
        }
    }

    // Precompute filtered Logcat lines for both UI and Save signature
    val filteredLogcat = remember(
        logcatEntries,
        logcatQuery,
        logcatExclude,
        logcatAppFilter,
        logcatOnlyPins,
        logcatPinnedKeys,
        logcatLevelLetter
    ) {
        val q = logcatQuery.trim().lowercase(Locale.ROOT)
        val excTokens = logcatExclude.trim().lowercase(Locale.ROOT)
            .split('|')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val minRank = LogcatLevel.rankOf(logcatLevelLetter)
        logcatEntries.filter { entry ->
            if (LogcatLevel.rankOf(entry.level) < minRank) return@filter false
            if (logcatAppFilter != "ALL" && entry.packageName != logcatAppFilter) return@filter false
            val pinKey = "${entry.timestampUsec}|${entry.tag}|${entry.pid}"
            if (logcatOnlyPins && pinKey !in logcatPinnedKeys) return@filter false
            val hay = "${entry.tag} ${entry.message} ${entry.pid} ${entry.packageName}".lowercase(Locale.ROOT)
            if (excTokens.any { hay.contains(it) }) return@filter false
            if (q.isNotEmpty() && !hay.contains(q)) return@filter false
            true
        }
    }

    val logcatAppChips = remember(logcatEntries) {
        logcatEntries
            .mapNotNull { it.packageName.takeIf { pkg -> pkg.contains('.') } }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(10)
            .map { it.key }
    }

    val currentSaveSignature = remember(
        logcatLive,
        logcatBufferKey,
        logcatLevelLetter,
        logcatAppFilter,
        logcatQuery,
        logcatExclude,
        filteredLogcat.size,
        filteredLogcat.lastOrNull()?.rawLine
    ) {
        "${if (logcatLive) "live" else "snap"}|$logcatBufferKey|$logcatLevelLetter|$logcatAppFilter|$logcatQuery|$logcatExclude|${filteredLogcat.size}|${filteredLogcat.lastOrNull()?.rawLine.orEmpty()}"
    }

    fun openExportOverlay() {
        exportResult = null
        exportFailed = false
        exportFraction = 0f
        exportStatusLabel = ""
        showExportOverlay = true
        scope.launch {
            exportDevSummary = summarySnapshot?.deviceSummary ?: LogDiagnosticsRepository.getDeviceExportSummary(context)
        }
    }

    fun openSaveLogcat() {
        saveFallbackNotice = null
        showSaveLogcatOverlay = true
        scope.launch {
            savedFiles = LogDiagnosticsRepository.listSavedLogcatFiles(context)
        }
    }

    fun shareZipResult(result: DiagnosticZipResult) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.cacheFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Lynx Diagnostic Report")
                clipData = ClipData.newRawUri("Lynx Diagnostic", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(intent, bi(isEn, "Bagikan paket diagnostik", "Share diagnostic archive")).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure {
            toast(bi(isEn, "Arsip tersimpan di ${result.displayLocation}", "Saved at ${result.displayLocation}"))
        }
    }

    Scaffold(
        containerColor = cs.surface,
        topBar = {
            LynxSubscreenTopBar(
                title = bi(isEn, "Pusat log & forensik", "Logs & forensics"),
                subtitle = bi(isEn, "Ringkasan, crash, logcat & kernel", "Summary, crashes, logcat & kernel"),
                onBack = onBack,
                backContentDescription = bi(isEn, "Kembali", "Back"),
                categoryIcon = Icons.Rounded.Terminal,
                categoryAccent = cs.primary,
                includeStatusBarPadding = true,
                actions = {
                    IconButton(
                        onClick = { showGuideSheet = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = bi(isEn, "Panduan membaca log", "Quick log guide"),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = { openExportOverlay() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = bi(isEn, "Ekspor diagnostik", "Export diagnostics"),
                            tint = cs.primary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val tabItems = remember(tabs, isEn) {
            tabs.map { tab ->
                LynxTabItem(label = if (isEn) tab.labelEn else tab.labelId)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LynxTabPager(
                pageCount = tabs.size,
                selectedPage = activeTabIndex,
                onPageSelected = { activeTabIndex = it },
                modifier = Modifier.fillMaxSize(),
                tabRow = { activePage, onSelectPage ->
                    Column {
                        LynxSegmentedTabRow(
                            tabs = tabItems,
                            selectedIndex = activePage.coerceIn(0, tabs.lastIndex),
                            onSelect = onSelectPage
                        )
                        if (liveRec.isActive) {
                            val remaining = if (liveRec.durationSeconds > 0) {
                                (liveRec.durationSeconds - liveRec.elapsedSeconds).coerceAtLeast(0)
                            } else 0
                            val timeLabel = if (liveRec.durationSeconds > 0) {
                                formatDurationLabel(remaining, isEn)
                            } else {
                                formatDurationLabel(liveRec.elapsedSeconds, isEn)
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = sem.warnContainer.copy(alpha = if (isDark) 0.55f else 0.72f),
                                border = BorderStroke(0.8.dp, sem.warn.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bi(
                                                isEn,
                                                "Rekam langsung aktif ($timeLabel)",
                                                "Live recording active ($timeLabel)"
                                            ),
                                            color = sem.onWarnContainer,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${formatBytesCompact(liveRec.capturedBytes)} / ${liveRec.maxMb} MB · ${liveRec.capturedLines} ${bi(isEn, "baris", "lines")}",
                                            color = sem.onWarnContainer.copy(alpha = 0.85f),
                                            fontSize = 11.sp
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            LogDiagnosticsRepository.stopLiveRecording()
                                            toast(
                                                bi(
                                                    isEn,
                                                    "Rekaman disimpan ke Download/Lynx/Logs/",
                                                    "Recording saved to Download/Lynx/Logs/"
                                                )
                                            )
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = cs.surface,
                                            contentColor = cs.onSurface
                                        ),
                                        modifier = Modifier.heightIn(min = 40.dp)
                                    ) {
                                        Text(bi(isEn, "Berhenti", "Stop"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            ) { page ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    when (tabs.getOrElse(page) { ForensicHubTab.SUMMARY }) {
                        ForensicHubTab.SUMMARY -> SummaryTabContent(
                            isEn = isEn,
                            summary = summarySnapshot,
                            fallbackPanic = uiState.diagnosticHubState.kernelPanic,
                            isLoading = summaryLoading,
                            showProbeList = showProbeList,
                            showRawPanic = showRawPanic,
                            onToggleProbeList = { showProbeList = !showProbeList },
                            onToggleRawPanic = { showRawPanic = !showRawPanic },
                            onRefresh = { refreshSummary() },
                            onJumpCrash = { filter ->
                                crashFilterKey = filter.key
                                activeTabIndex = ForensicHubTab.CRASH.index
                            },
                            onJumpSelinux = {
                                kernelSubTabKey = KernelSubTab.SELINUX_LMK.key
                                activeTabIndex = ForensicHubTab.KERNEL.index
                            },
                            onJumpLogcatErrors = {
                                logcatLevelLetter = LogcatLevel.E.letter
                                activeTabIndex = ForensicHubTab.LOGCAT.index
                            },
                            onOpenLiveRec = { showLiveRecSheet = true },
                            onOpenExport = { openExportOverlay() },
                            onCopySummary = {
                                scope.launch {
                                    val txt = LogDiagnosticsRepository.generateQuickSummary()
                                    copyText(
                                        txt,
                                        bi(isEn, "Ringkasan diagnostik disalin", "Diagnostic summary copied")
                                    )
                                }
                            },
                            onCopyRawPanic = { raw ->
                                copyText(raw, bi(isEn, "Buffer kmsg disalin", "kmsg buffer copied"))
                            }
                        )

                        ForensicHubTab.CRASH -> CrashAndAnrTabContent(
                            isEn = isEn,
                            incidents = crashIncidents,
                            isLoading = crashLoading,
                            filterKey = crashFilterKey,
                            onFilterChange = { crashFilterKey = it },
                            onRefresh = { refreshCrashes() },
                            onSelectIncident = { inc ->
                                selectedIncident = inc
                                selectedTimeline = emptyList()
                                timelineLoading = true
                                scope.launch {
                                    selectedTimeline = LogDiagnosticsRepository.buildIncidentTimeline(inc)
                                    timelineLoading = false
                                }
                            }
                        )

                        ForensicHubTab.LOGCAT -> LogcatTabContent(
                            isEn = isEn,
                            entries = filteredLogcat,
                            totalCount = logcatEntries.size,
                            isLoading = logcatLoading,
                            isLive = logcatLive,
                            query = logcatQuery,
                            exclude = logcatExclude,
                            bufferKey = logcatBufferKey,
                            levelLetter = logcatLevelLetter,
                            appFilter = logcatAppFilter,
                            appChips = logcatAppChips,
                            showAdv = logcatShowAdv,
                            onlyPins = logcatOnlyPins,
                            pinKeys = logcatPinnedKeys,
                            wrapLines = logcatWrap,
                            onQueryChange = { logcatQuery = it },
                            onExcludeChange = { logcatExclude = it },
                            onToggleLive = {
                                logcatLive = !logcatLive
                                toast(
                                    if (logcatLive) bi(isEn, "Live stream aktif (jeda otomatis saat keluar)", "Live stream ON (auto-pauses on leave)")
                                    else bi(isEn, "Live stream dijeda", "Live stream paused")
                                )
                            },
                            onToggleAdv = { logcatShowAdv = !logcatShowAdv },
                            onToggleOnlyPins = { logcatOnlyPins = !logcatOnlyPins },
                            onToggleWrap = { logcatWrap = !logcatWrap },
                            onAppFilterChange = { logcatAppFilter = it },
                            onBufferChange = { buf ->
                                logcatBufferKey = buf
                                refreshLogcat()
                            },
                            onLevelChange = { lvl ->
                                logcatLevelLetter = lvl
                                refreshLogcat()
                            },
                            onRefresh = { refreshLogcat() },
                            onCopyFiltered = {
                                val text = filteredLogcat.joinToString("\n") { it.rawLine }
                                copyText(
                                    text,
                                    bi(isEn, "Hasil filter logcat disalin", "Filtered logcat copied")
                                )
                            },
                            onOpenSave = { openSaveLogcat() },
                            onSelectEntry = { selectedLogcatEntry = it }
                        )

                        ForensicHubTab.KERNEL -> KernelAndLynxTabContent(
                            isEn = isEn,
                            subTabKey = kernelSubTabKey,
                            onSubTabChange = { kernelSubTabKey = it },
                            dmesgEntries = dmesgEntries,
                            dmesgLoading = dmesgLoading,
                            dmesgLive = dmesgLive,
                            dmesgQuery = dmesgQuery,
                            dmesgWallClock = dmesgWallClock,
                            onDmesgQueryChange = { q, isRegex ->
                                dmesgQuery = q
                                dmesgQueryIsRegex = isRegex
                                refreshDmesg(q, isRegex, dmesgWallClock)
                            },
                            onDmesgToggleLive = { dmesgLive = !dmesgLive },
                            onDmesgToggleWallClock = {
                                dmesgWallClock = !dmesgWallClock
                                refreshDmesg(dmesgQuery, dmesgQueryIsRegex, dmesgWallClock)
                            },
                            onDmesgRefresh = { refreshDmesg() },
                            onDmesgCopy = {
                                copyText(
                                    dmesgEntries.joinToString("\n") { it.rawLine },
                                    bi(isEn, "Log dmesg disalin", "dmesg log copied")
                                )
                            },
                            health = kernelHealth,
                            healthLoading = healthLoading,
                            onHealthRefresh = { refreshKernelHealth() },
                            nativeStatus = uiState.nativeStatus,
                            lynxSources = lynxSources,
                            selectedLynxPath = selectedLynxPath,
                            lynxLines = lynxLines,
                            lynxFilter = lynxFilter,
                            lynxLoading = lynxLoading,
                            onLynxSourceSelect = { path ->
                                selectedLynxPath = path
                                refreshLynxLogs(path, lynxFilter)
                            },
                            onLynxFilterChange = { f ->
                                lynxFilter = f
                                refreshLynxLogs(selectedLynxPath, f)
                            },
                            onLynxRefresh = { refreshLynxLogs(selectedLynxPath, lynxFilter) },
                            onLynxCopy = {
                                copyText(
                                    lynxLines.joinToString("\n"),
                                    bi(isEn, "Log mesin Lynx disalin", "Lynx engine log copied")
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    // ── COMPACT SHEET: Panduan membaca log (?) ───────────────────────────────
    if (showGuideSheet) {
        LynxModalBottomSheet(
            title = bi(isEn, "Panduan membaca log", "Quick log guide"),
            onDismiss = { showGuideSheet = false }
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GuideSection(
                        title = "Logcat (V / D / I / W / E / F)",
                        body = bi(
                            isEn,
                            "Catatan aktivitas aplikasi & Android. V/D = detail, I = info normal, W = peringatan, E = error, F = fatal/crash.",
                            "App and Android logs. V/D = verbose/debug, I = info, W = warning, E = error, F = fatal."
                        )
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                    GuideSection(
                        title = "Dmesg & Kernel Panic",
                        body = bi(
                            isEn,
                            "Pesan langsung dari kernel & hardware (suhu, GPU, baterai, storage). Kernel Panic berarti HP restart paksa akibat error fatal kernel.",
                            "Direct kernel and hardware messages. Kernel Panic means a forced restart from a fatal kernel error."
                        )
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                    GuideSection(
                        title = "ANR & Tombstone",
                        body = bi(
                            isEn,
                            "ANR = aplikasi macet lebih dari 5 detik. Tombstone = jejak crash pustaka native (C/C++) yang tersimpan di sistem.",
                            "ANR = app froze over 5 seconds. Tombstone = native C/C++ crash trace."
                        )
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                    GuideSection(
                        title = bi(isEn, "Hemat baterai & RAM", "Light on battery & RAM"),
                        body = bi(
                            isEn,
                            "Log hanya dibaca saat halaman ini dibuka (bawaan: Snapshot). Mode Live berhenti otomatis saat keluar halaman atau berpindah tab.",
                            "Logs are read only while this screen is open (default: Snapshot). Live mode pauses automatically when you leave."
                        )
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { showGuideSheet = false },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(bi(isEn, "Mengerti", "Got it"))
            }
        }
    }

    // ── COMPACT SHEET: Rekam langsung log ────────────────────────────────────
    if (showLiveRecSheet) {
        val presets = remember(isEn) {
            listOf(
                "30" to bi(isEn, "30 dtk", "30s"),
                "120" to bi(isEn, "2 mnt", "2m"),
                "300" to bi(isEn, "5 mnt", "5m"),
                "0" to bi(isEn, "Bebas", "Manual"),
                "custom" to bi(isEn, "Kustom", "Custom")
            )
        }
        val finalDurationSec = if (recModeKey == "custom") {
            val n = recCustomVal.toIntOrNull()?.coerceIn(1, 120) ?: 1
            if (recCustomUnit == "m") n * 60 else n
        } else {
            recModeKey.toIntOrNull() ?: 120
        }

        LynxModalBottomSheet(
            title = bi(isEn, "Rekam langsung log", "Live log recording"),
            subtitle = bi(isEn, "Berhenti kapan saja dari halaman ini", "Stop anytime from this page"),
            onDismiss = { showLiveRecSheet = false }
        ) {
            Text(
                text = bi(
                    isEn,
                    "Merekam logcat, dmesg, dan event langsung ke berkas selama durasi yang dipilih.",
                    "Records logcat, dmesg, and events directly to a file for the selected duration."
                ),
                color = cs.onSurfaceVariant,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .guardParentPagerSwipe()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (key, label) ->
                    CompactSelectableChip(
                        label = label,
                        selected = recModeKey == key,
                        onClick = { recModeKey = key }
                    )
                }
            }

            if (recModeKey == "custom") {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = recCustomVal,
                        onValueChange = { raw ->
                            recCustomVal = raw.filter(Char::isDigit).take(3)
                        },
                        singleLine = true,
                        placeholder = { Text("1–120") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = cs.surfaceContainer,
                            unfocusedContainerColor = cs.surfaceContainer,
                            focusedBorderColor = cs.primary,
                            unfocusedBorderColor = cs.outlineVariant
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerHigh
                    ) {
                        Row(modifier = Modifier.padding(4.dp)) {
                            listOf("s" to bi(isEn, "dtk", "sec"), "m" to bi(isEn, "mnt", "min")).forEach { (unit, label) ->
                                val active = recCustomUnit == unit
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (active) cs.surface else Color.Transparent,
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { recCustomUnit = unit }
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            label,
                                            color = if (active) cs.onSurface else cs.onSurfaceVariant,
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoKvRow(bi(isEn, "Durasi", "Duration"), formatDurationLabel(finalDurationSec, isEn))
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                    InfoKvRow(bi(isEn, "Pengaman ukuran", "Size safeguard"), bi(isEn, "Maks 25 MB / sesi", "Max 25 MB / session"))
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                    InfoKvRow(
                        bi(isEn, "Latar belakang", "Background behavior"),
                        bi(isEn, "Aktif selama app berjalan", "Active while app runs"),
                        valueColor = sem.warn
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                    InfoKvRow(bi(isEn, "Lokasi simpan", "Saved to"), "Download/Lynx/Logs/", mono = true)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showLiveRecSheet = false },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(bi(isEn, "Batal", "Cancel"))
                }
                Button(
                    onClick = {
                        showLiveRecSheet = false
                        LogDiagnosticsRepository.startLiveRecording(
                            context = context,
                            modeKey = recModeKey,
                            customValue = recCustomVal,
                            customUnit = recCustomUnit,
                            durationSeconds = finalDurationSec
                        )
                        toast(
                            bi(
                                isEn,
                                "Rekam langsung aktif (${formatDurationLabel(finalDurationSec, isEn)})",
                                "Live recording active (${formatDurationLabel(finalDurationSec, isEn)})"
                            )
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        bi(
                            isEn,
                            "Mulai (${formatDurationLabel(finalDurationSec, isEn)})",
                            "Start (${formatDurationLabel(finalDurationSec, isEn)})"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // ── FULL-SCREEN OVERLAY: Ekspor diagnostik (single door, 5 human rows) ───
    if (showExportOverlay) {
        val dev = exportDevSummary
        val includedRows = remember(isEn) {
            listOf(
                bi(isEn, "Crash & aplikasi", "Crashes & apps") to
                    bi(isEn, "Force close, ANR, tombstone, exit info", "Force close, ANR, tombstones, exit info"),
                bi(isEn, "Logcat & kernel", "Logcat & kernel") to
                    bi(isEn, "6 buffer, dmesg, pstore, SELinux", "6 buffers, dmesg, pstore, SELinux"),
                bi(isEn, "Memori & hardware", "Memory & hardware") to
                    bi(isEn, "PSI, LMK, suhu, daya, GPU, storage", "PSI, LMK, thermals, power, GPU, storage"),
                bi(isEn, "Mesin Lynx", "Lynx engine") to
                    bi(isEn, "Log layanan, profil & konfigurasi", "Service logs, profile & config"),
                bi(isEn, "Info perangkat", "Device info") to
                    bi(isEn, "Spesifikasi, ROM, kernel & aplikasi", "Specs, ROM, kernel & apps")
            )
        }
        val doneRes = exportResult

        LynxFullScreenOverlay(
            title = bi(isEn, "Ekspor diagnostik", "Export diagnostics"),
            subtitle = "Download/Lynx/ · ±1,8 MB",
            scrollableBody = true,
            onDismiss = { if (!exportInProgress) showExportOverlay = false },
            bottomBar = {
                if (doneRes != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showExportOverlay = false },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(bi(isEn, "Tutup", "Close"))
                        }
                        Button(
                            onClick = { shareZipResult(doneRes) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(bi(isEn, "Bagikan", "Share"))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showExportOverlay = false },
                            enabled = !exportInProgress,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(bi(isEn, "Batal", "Cancel"))
                        }
                        Button(
                            onClick = {
                                exportInProgress = true
                                exportFailed = false
                                exportFraction = 0.04f
                                exportStatusLabel = bi(isEn, "Menyiapkan...", "Preparing...")
                                scope.launch {
                                    val res = LogDiagnosticsRepository.exportDiagnosticBundle(
                                        context = context,
                                        includeFullDevicePassport = true,
                                        mirrorToDownloads = true,
                                        onProgress = { frac, label ->
                                            exportFraction = frac
                                            exportStatusLabel = label
                                        }
                                    )
                                    exportInProgress = false
                                    if (res != null) {
                                        exportResult = res
                                        exportFraction = 1f
                                        toast(bi(isEn, "Arsip tersimpan di ${res.displayLocation}", "Saved to ${res.displayLocation}"))
                                    } else {
                                        exportFailed = true
                                        toast(bi(isEn, "Gagal membuat arsip .zip", "Failed to create .zip archive"))
                                    }
                                }
                            },
                            enabled = !exportInProgress,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(bi(isEn, "Ekspor .zip", "Export .zip"))
                        }
                    }
                }
            }
        ) {
            // Device summary card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = bi(isEn, "Informasi perangkat", "Device summary"),
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    InfoKvRow(bi(isEn, "Perangkat", "Device"), dev?.androidLabel ?: "…")
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    InfoKvRow(bi(isEn, "RAM & slot", "RAM & slot"), dev?.socAndRam ?: "…")
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    InfoKvRow("Kernel", dev?.kernelAndSelinux ?: "…")
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    InfoKvRow("Lynx", dev?.lynxVersion ?: "…")
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    InfoKvRow(bi(isEn, "Baterai & ruang", "Battery & free"), dev?.batteryAndDataFree ?: "…")
                }
            }

            Spacer(Modifier.height(12.dp))

            // 5-row human archive scope (zero raw dev filenames!)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = bi(isEn, "Cakupan arsip", "Included in archive"),
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    includedRows.forEachIndexed { idx, (title, desc) ->
                        if (idx > 0) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, color = cs.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(desc, color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = bi(
                    isEn,
                    "Data pribadi sensitif disembunyikan otomatis.",
                    "Sensitive device identifiers are hidden automatically."
                ),
                color = cs.onSurfaceVariant,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            if (exportInProgress || doneRes != null || exportFailed) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (doneRes != null) sem.safeContainer.copy(alpha = 0.45f)
                    else if (exportFailed) cs.errorContainer.copy(alpha = 0.45f)
                    else cs.surfaceContainerHigh,
                    border = BorderStroke(
                        0.6.dp,
                        if (doneRes != null) sem.safe.copy(alpha = 0.5f)
                        else if (exportFailed) cs.error.copy(alpha = 0.5f)
                        else cs.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (exportInProgress) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(exportStatusLabel, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text("${(exportFraction * 100).toInt()}%", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { exportFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } else if (doneRes != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = sem.safe, modifier = Modifier.size(20.dp))
                                Text(
                                    bi(isEn, "Arsip berhasil dibuat", "Archive created"),
                                    color = sem.safe,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                "${doneRes.displayLocation} · ${formatBytesCompact(doneRes.sizeBytes)}",
                                color = cs.onSurface,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            if (doneRes.usedFallbackPath) {
                                Text(
                                    bi(
                                        isEn,
                                        "Catatan: disimpan di folder cadangan aplikasi karena Download publik dibatasi.",
                                        "Note: saved to app storage fallback because public Downloads was unavailable."
                                    ),
                                    color = sem.warn,
                                    fontSize = 11.sp
                                )
                            }
                        } else {
                            Text(
                                bi(isEn, "Gagal mengekspor arsip diagnostik.", "Failed to export diagnostic archive."),
                                color = cs.error,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    // ── FULL-SCREEN OVERLAY: Simpan Logcat ───────────────────────────────────
    if (showSaveLogcatOverlay) {
        val nextName = remember(logcatLive, savedFiles.size) {
            LogDiagnosticsRepository.previewNextLogcatFilename(context, isLive = logcatLive)
        }
        val isDup = remember(currentSaveSignature, savedFiles.size) {
            !logcatLive && LogDiagnosticsRepository.isDuplicateLogcatSignature(context, currentSaveSignature)
        }
        val totalKb = savedFiles.sumOf { it.sizeBytes } / 1024L

        fun performSave(allBuffers: Boolean) {
            isSavingLogcat = true
            scope.launch {
                val res = LogDiagnosticsRepository.saveLogcatToFile(
                    context = context,
                    isLive = logcatLive,
                    saveAllBuffers = allBuffers,
                    filteredEntries = filteredLogcat,
                    signatureRaw = currentSaveSignature
                )
                savedFiles = LogDiagnosticsRepository.listSavedLogcatFiles(context)
                isSavingLogcat = false
                saveFallbackNotice = if (res.usedFallback) res.displayLocation else null
                toast(
                    bi(
                        isEn,
                        "Tersimpan: ${res.file.name} (${formatBytesCompact(res.file.sizeBytes)})",
                        "Saved: ${res.file.name} (${formatBytesCompact(res.file.sizeBytes)})"
                    )
                )
            }
        }

        LynxFullScreenOverlay(
            title = bi(isEn, "Simpan Logcat", "Save Logcat"),
            subtitle = if (logcatLive) {
                bi(isEn, "Perekaman Live tetap berjalan", "Live stream keeps running")
            } else {
                bi(isEn, "Riwayat disimpan lokal", "History stored locally")
            },
            scrollableBody = true,
            onDismiss = { showSaveLogcatOverlay = false }
        ) {
            if (isDup) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = sem.warnContainer.copy(alpha = if (isDark) 0.5f else 0.7f),
                    border = BorderStroke(0.6.dp, sem.warn.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = bi(
                            isEn,
                            "Isi belum berubah sejak simpan terakhir. Tetap bisa disimpan sebagai salinan baru bila perlu.",
                            "No new lines since the last save. You can still save an extra copy."
                        ),
                        color = sem.onWarnContainer,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            if (saveFallbackNotice != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = sem.warnContainer.copy(alpha = 0.45f),
                    border = BorderStroke(0.6.dp, sem.warn.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = bi(
                            isEn,
                            "Folder Download publik tidak dapat ditulis. Disimpan ke: $saveFallbackNotice",
                            "Public Downloads unavailable. Saved to: $saveFallbackNotice"
                        ),
                        color = sem.onWarnContainer,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoKvRow(
                        bi(isEn, "Penamaan", "Naming"),
                        bi(isEn, "Berkas baru per simpan", "New file each save"),
                        valueColor = sem.safe
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    InfoKvRow(bi(isEn, "Nama berkas baru", "New filename"), nextName, mono = true)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    InfoKvRow(bi(isEn, "Folder", "Folder"), "Download/Lynx/Logs/", mono = true)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { performSave(allBuffers = false) },
                    enabled = !isSavingLogcat && filteredLogcat.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        bi(isEn, "Simpan filter aktif", "Save filtered"),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = { performSave(allBuffers = true) },
                    enabled = !isSavingLogcat,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        bi(isEn, "Simpan semua buffer", "Save all buffers"),
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = bi(
                    isEn,
                    "Riwayat tersimpan (${savedFiles.size} berkas · $totalKb KB)",
                    "Saved files (${savedFiles.size} · $totalKb KB)"
                ),
                color = cs.onSurface,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (savedFiles.isEmpty()) {
                    Text(
                        text = bi(isEn, "Belum ada berkas tersimpan.", "No saved files yet."),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        savedFiles.forEachIndexed { idx, file ->
                            if (idx > 0) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        file.name,
                                        color = cs.onSurface,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${file.modeLabel} · ${file.lineCount} ${bi(isEn, "baris", "lines")} · ${formatBytesCompact(file.sizeBytes)}",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            LogDiagnosticsRepository.deleteSavedLogcatFile(context, file)
                                            savedFiles = LogDiagnosticsRepository.listSavedLogcatFiles(context)
                                            toast(bi(isEn, "Berkas dihapus", "File deleted"))
                                        }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = bi(isEn, "Hapus", "Delete"),
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    // ── FULL-SCREEN OVERLAY: Detail Crash/ANR & Lini masa ────────────────────
    selectedIncident?.let { inc ->
        LynxFullScreenOverlay(
            title = inc.packageName,
            subtitle = "${inc.tag} · ${inc.timestamp}",
            scrollableBody = true,
            onDismiss = { selectedIncident = null },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            logcatQuery = inc.packageName.substringAfterLast('.')
                            selectedIncident = null
                            activeTabIndex = ForensicHubTab.LOGCAT.index
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(bi(isEn, "Cari di Logcat", "Find in Logcat"), maxLines = 1)
                    }
                    Button(
                        onClick = {
                            copyText(
                                inc.fullLog,
                                bi(isEn, "Detail kejadian disalin", "Incident details copied")
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(bi(isEn, "Salin", "Copy"))
                    }
                }
            }
        ) {
            if (inc.plainSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.secondaryContainer.copy(alpha = if (isDark) 0.55f else 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = inc.plainSummary,
                        color = cs.onSecondaryContainer,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            Text(
                text = bi(isEn, "Lini masa kejadian", "Event timeline"),
                color = cs.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                when {
                    timelineLoading -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                    selectedTimeline.isEmpty() -> Text(
                        bi(isEn, "Tidak ada event sekitar yang terekam.", "No surrounding events captured."),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                    else -> Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        selectedTimeline.forEach { ev ->
                            val badgeColor = when (ev.severity) {
                                "err" -> cs.error
                                "warn" -> sem.warn
                                "ok" -> sem.safe
                                else -> cs.onSurfaceVariant
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    ev.time,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = badgeColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        ev.source,
                                        color = badgeColor,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    ev.text,
                                    color = cs.onSurface,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = bi(isEn, "Jejak stack trace lengkap", "Full stack trace"),
                color = cs.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerLowest,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .guardParentPagerSwipe()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Text(
                        text = inc.fullLog,
                        color = cs.onSurface,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    // ── FULL-SCREEN OVERLAY: Detail baris Logcat & konteks ───────────────────
    selectedLogcatEntry?.let { entry ->
        val pinKey = "${entry.timestampUsec}|${entry.tag}|${entry.pid}"
        val isPinned = pinKey in logcatPinnedKeys
        val idx = logcatEntries.indexOfFirst { it.id == entry.id }
        val ctxRows = if (idx >= 0) {
            logcatEntries.subList((idx - 20).coerceAtLeast(0), (idx + 21).coerceAtMost(logcatEntries.size))
        } else listOf(entry)

        LynxFullScreenOverlay(
            title = "${entry.level}/${entry.tag}",
            subtitle = "${entry.buffer} · PID ${entry.pid}",
            scrollableBody = true,
            onDismiss = { selectedLogcatEntry = null },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            logcatPinnedKeys = if (isPinned) logcatPinnedKeys - pinKey else logcatPinnedKeys + pinKey
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(
                            if (isPinned) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (isPinned) bi(isEn, "Hapus tanda", "Unpin") else bi(isEn, "Tandai", "Pin"),
                            maxLines = 1
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            logcatQuery = entry.tag
                            selectedLogcatEntry = null
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(bi(isEn, "Filter tag", "Filter tag"), maxLines = 1)
                    }
                    Button(
                        onClick = {
                            copyText(entry.rawLine, bi(isEn, "Baris disalin", "Line copied"))
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, bi(isEn, "Salin", "Copy"), modifier = Modifier.size(18.dp))
                    }
                }
            }
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoKvRow("Buffer / PID / TID", "${entry.buffer} · ${entry.pid}/${entry.tid}", mono = true)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    InfoKvRow(bi(isEn, "Waktu presisi", "Exact time"), entry.timestampUsec.ifBlank { "-" }, mono = true)
                    if (entry.packageName.isNotBlank()) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(bi(isEn, "Paket", "Package"), color = cs.onSurfaceVariant, fontSize = 12.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AppIconImage(
                                    packageName = entry.packageName,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                                Text(entry.packageName, color = cs.onSurface, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    Text(
                        text = entry.message,
                        color = cs.onSurface,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 17.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = bi(isEn, "Konteks sekitar (±20 baris)", "Surrounding context (±20 lines)"),
                color = cs.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerLowest,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ctxRows.forEach { r ->
                        val isTarget = r.id == entry.id
                        Text(
                            text = "${r.timestampUsec.substringAfter(' ')} ${r.level}/${r.tag}: ${r.message}",
                            color = if (isTarget) cs.primary else cs.onSurfaceVariant,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isTarget) FontWeight.Bold else FontWeight.Normal,
                            lineHeight = 14.5.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isTarget) cs.primaryContainer.copy(alpha = 0.35f) else Color.Transparent,
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ── TAB 1: RINGKASAN ─────────────────────────────────────────────────────────

@Composable
private fun SummaryTabContent(
    isEn: Boolean,
    summary: ForensicSummarySnapshot?,
    fallbackPanic: com.noir.lynx.feature.system.model.KernelPanicDetails,
    isLoading: Boolean,
    showProbeList: Boolean,
    showRawPanic: Boolean,
    onToggleProbeList: () -> Unit,
    onToggleRawPanic: () -> Unit,
    onRefresh: () -> Unit,
    onJumpCrash: (CrashFilterCategory) -> Unit,
    onJumpSelinux: () -> Unit,
    onJumpLogcatErrors: () -> Unit,
    onOpenLiveRec: () -> Unit,
    onOpenExport: () -> Unit,
    onCopySummary: () -> Unit,
    onCopyRawPanic: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val panic = summary?.kernelPanic ?: fallbackPanic
    val isAbnormal = panic.isAbnormalReboot
    val showRaw = showRawPanic || isAbnormal
    val crashCount = summary?.crashCount ?: 0
    val exitCount = summary?.exitInfoCount ?: 0
    val avcCount = summary?.avcCount ?: 0
    val lcErrCount = summary?.logcatErrorCount ?: 0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "sum_hero") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isAbnormal) cs.errorContainer.copy(alpha = 0.25f) else cs.surfaceContainerLow,
                border = BorderStroke(
                    0.8.dp,
                    if (isAbnormal) cs.error.copy(alpha = 0.55f) else sem.safe.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = if (isAbnormal) {
                                    bi(isEn, "Restart tidak wajar / kernel panic", "Abnormal restart / kernel panic")
                                } else {
                                    bi(isEn, "Boot terakhir normal", "Last boot was clean")
                                },
                                color = if (isAbnormal) cs.error else sem.safe,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "boot_reason: ${panic.bootReason.ifBlank { "Normal" }}" +
                                    (if (!summary?.uptimeLabel.isNullOrBlank()) " · ${summary?.uptimeLabel}" else ""),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                        IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                            if (isLoading) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = bi(isEn, "Segarkan", "Refresh"),
                                    tint = if (isAbnormal) cs.error else cs.primary
                                )
                            }
                        }
                    }

                    if (isAbnormal && panic.panicSignature.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.surfaceContainerLowest,
                            border = BorderStroke(0.6.dp, cs.error.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = panic.panicSignature,
                                color = cs.error,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // 2x2 clickable metric tiles
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryMetricTile(
                            title = bi(isEn, "Crash & ANR", "Crash & ANR"),
                            value = "$crashCount",
                            sub = bi(isEn, "Dropbox, tombstone, ANR", "Dropbox, tombstone, ANR"),
                            tone = if (crashCount > 0) "warn" else "ok",
                            onClick = { onJumpCrash(CrashFilterCategory.ALL) },
                            modifier = Modifier.weight(1f)
                        )
                        SummaryMetricTile(
                            title = "Exit Info / LMK",
                            value = "$exitCount",
                            sub = bi(isEn, "App ditutup karena RAM", "Killed by low memory"),
                            tone = if (exitCount > 0) "warn" else "ok",
                            onClick = { onJumpCrash(CrashFilterCategory.EXIT) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryMetricTile(
                            title = "SELinux & HW",
                            value = "$avcCount avc",
                            sub = bi(isEn, "Denial, PSI & subsistem", "Denials, PSI & HW"),
                            tone = if (avcCount > 0) "warn" else "ok",
                            onClick = onJumpSelinux,
                            modifier = Modifier.weight(1f)
                        )
                        SummaryMetricTile(
                            title = "Logcat",
                            value = "$lcErrCount err",
                            sub = bi(isEn, "6 buffer + jam presisi", "6 buffers + usec clock"),
                            tone = if (lcErrCount > 0) "warn" else "ok",
                            onClick = onJumpLogcatErrors,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item(key = "sum_note") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHigh.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Info, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = bi(
                            isEn,
                            "Log dibaca saat halaman ini dibuka. Gunakan Rekam langsung untuk menyimpan aliran log ke berkas.",
                            "Logs are read while this screen is open. Use Live record to save the stream to file."
                        ),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.8.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        item(key = "sum_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onOpenLiveRec,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(bi(isEn, "Rekam langsung", "Live record"), maxLines = 1)
                    }
                    Button(
                        onClick = onOpenExport,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(bi(isEn, "Ekspor .zip lengkap", "Full .zip export"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedButton(
                    onClick = onCopySummary,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(bi(isEn, "Salin ringkasan teks", "Copy text summary"))
                }
            }
        }

        item(key = "sum_probes") {
            val probes = summary?.collectorProbes.orEmpty()
            AccordionToggleRow(
                title = bi(
                    isEn,
                    "Status sumber log (${probes.size} probe)",
                    "Log source status (${probes.size} probes)"
                ),
                expanded = showProbeList,
                onClick = onToggleProbeList
            )
            if (showProbeList) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(0.6.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (probes.isEmpty()) {
                        Text(
                            bi(isEn, "Memuat status sumber...", "Loading source status..."),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    } else {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            probes.forEachIndexed { idx, p ->
                                if (idx > 0) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(p.name, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(p.detail, color = cs.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    val pillColor = when (p.status) {
                                        CollectorStatus.OK -> sem.safe
                                        CollectorStatus.EMPTY, CollectorStatus.TRUNCATED -> sem.warn
                                        CollectorStatus.UNAVAILABLE -> cs.error
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = pillColor.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            p.status.name,
                                            color = pillColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "sum_raw_panic") {
            AccordionToggleRow(
                title = if (showRaw) {
                    bi(isEn, "Sembunyikan pstore / last_kmsg mentah", "Hide raw pstore / last_kmsg")
                } else {
                    bi(isEn, "Lihat pstore / last_kmsg mentah", "View raw pstore / last_kmsg")
                },
                expanded = showRaw,
                onClick = onToggleRawPanic
            )
            if (showRaw) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(cs.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "PSTORE & LAST_KMSG",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(onClick = { onCopyRawPanic(panic.fullLog) }) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(bi(isEn, "Salin", "Copy"), fontSize = 11.5.sp)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .guardParentPagerSwipe()
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = panic.fullLog.take(8000).ifBlank { bi(isEn, "Kosong.", "Empty.") },
                                color = cs.onSurface,
                                fontSize = 10.8.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
    }
}

@Composable
private fun SummaryMetricTile(
    title: String,
    value: String,
    sub: String,
    tone: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val accent = if (tone == "warn") sem.warn else sem.safe
    val bg = if (tone == "warn") sem.warnContainer.copy(alpha = 0.25f) else sem.safeContainer.copy(alpha = 0.22f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(0.6.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = cs.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = cs.onSurfaceVariant, fontSize = 10.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AccordionToggleRow(
    title: String,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(0.6.dp, cs.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = cs.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = cs.onSurfaceVariant
            )
        }
    }
}

// ── TAB 2: CRASH & ANR ───────────────────────────────────────────────────────

@Composable
private fun CrashAndAnrTabContent(
    isEn: Boolean,
    incidents: List<AndroidCrashIncident>,
    isLoading: Boolean,
    filterKey: String,
    onFilterChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onSelectIncident: (AndroidCrashIncident) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val filters = remember { CrashFilterCategory.entries }
    val filtered = remember(incidents, filterKey) {
        when (filterKey) {
            CrashFilterCategory.CRASH.key -> incidents.filter { it.tag == "data_app_crash" }
            CrashFilterCategory.ANR.key -> incidents.filter { it.tag.contains("anr", ignoreCase = true) }
            CrashFilterCategory.NATIVE.key -> incidents.filter { it.tag == "tombstone" || it.tag.contains("native", ignoreCase = true) }
            CrashFilterCategory.EXIT.key -> incidents.filter { it.tag == "exit_info" }
            CrashFilterCategory.SYSTEM.key -> incidents.filter { it.tag.contains("system_", ignoreCase = true) || it.tag.contains("watchdog", ignoreCase = true) }
            else -> incidents
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "cr_hdr") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.6.dp, if (incidents.isEmpty()) sem.safe.copy(alpha = 0.35f) else cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = if (incidents.isEmpty()) {
                                bi(isEn, "Tidak ada crash tercatat", "No crashes recorded")
                            } else {
                                bi(
                                    isEn,
                                    "Menampilkan ${filtered.size} dari ${incidents.size} kejadian",
                                    "Showing ${filtered.size} of ${incidents.size} events"
                                )
                            },
                            color = if (incidents.isEmpty()) sem.safe else cs.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Dropbox · ExitInfo · Tombstones · /data/anr",
                            color = cs.onSurfaceVariant,
                            fontSize = 11.2.sp
                        )
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Refresh, bi(isEn, "Segarkan", "Refresh"), tint = cs.primary)
                    }
                }
            }
        }

        if (incidents.isNotEmpty()) {
            item(key = "cr_filters") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .guardParentPagerSwipe(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filters, key = { it.key }) { cat ->
                        val label = if (cat == CrashFilterCategory.ALL) {
                            "${if (isEn) cat.labelEn else cat.labelId} (${incidents.size})"
                        } else if (isEn) cat.labelEn else cat.labelId
                        CompactSelectableChip(
                            label = label,
                            selected = filterKey == cat.key,
                            onClick = { onFilterChange(cat.key) }
                        )
                    }
                }
            }
        }

        when {
            isLoading -> item(key = "cr_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
            }
            incidents.isEmpty() -> item(key = "cr_clean") {
                EmptyStateCard(
                    title = bi(isEn, "Bersih", "Clean"),
                    body = bi(
                        isEn,
                        "Tidak ada force close, ANR, exit-info, atau tombstone terbaru.",
                        "No recent force closes, ANRs, exit-info, or tombstones."
                    )
                )
            }
            filtered.isEmpty() -> item(key = "cr_nomatch") {
                EmptyStateCard(
                    title = bi(isEn, "Tidak ada yang cocok", "No matches"),
                    body = bi(isEn, "Coba pilih filter kategori lain.", "Try another category filter.")
                )
            }
            else -> itemsIndexed(filtered, key = { idx, item -> "${item.id}_$idx" }) { _, inc ->
                val badgeTxt = when {
                    inc.tag == "tombstone" || inc.tag.contains("native", ignoreCase = true) -> "NATIVE"
                    inc.tag == "exit_info" -> "EXIT"
                    inc.tag.contains("anr", ignoreCase = true) -> "ANR"
                    inc.tag.contains("system_", ignoreCase = true) || inc.tag.contains("watchdog", ignoreCase = true) -> "SYS"
                    else -> "CRASH"
                }
                val isWarn = badgeTxt == "ANR" || badgeTxt == "EXIT" || badgeTxt == "SYS"
                val tagColor = if (isWarn) sem.warn else cs.error

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(0.6.dp, cs.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectIncident(inc) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppIconImage(
                            packageName = inc.packageName,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(cs.surfaceContainerHigh)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    inc.packageName,
                                    color = cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = tagColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        badgeTxt,
                                        color = tagColor,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                if (inc.count > 1) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = cs.surfaceContainerHighest
                                    ) {
                                        Text(
                                            "×${inc.count}",
                                            color = cs.onSurface,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                inc.plainSummary.ifBlank { inc.stackTraceSnippet },
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                            Text(
                                "${inc.timestamp.replace(Regex("""^(\d{4}-\d{2}-\d{2})-(\d{2})-(\d{2})-(\d{2})$"""), "$1 $2:$3:$4")} · ${bi(isEn, "Lini masa", "Timeline")}",
                                color = cs.onSurfaceVariant.copy(alpha = 0.78f),
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
    }
}

// ── TAB 3: LOGCAT ────────────────────────────────────────────────────────────

@Composable
private fun LogcatTabContent(
    isEn: Boolean,
    entries: List<LogcatEntry>,
    totalCount: Int,
    isLoading: Boolean,
    isLive: Boolean,
    query: String,
    exclude: String,
    bufferKey: String,
    levelLetter: String,
    appFilter: String,
    appChips: List<String>,
    showAdv: Boolean,
    onlyPins: Boolean,
    pinKeys: Set<String>,
    wrapLines: Boolean,
    onQueryChange: (String) -> Unit,
    onExcludeChange: (String) -> Unit,
    onToggleLive: () -> Unit,
    onToggleAdv: () -> Unit,
    onToggleOnlyPins: () -> Unit,
    onToggleWrap: () -> Unit,
    onAppFilterChange: (String) -> Unit,
    onBufferChange: (String) -> Unit,
    onLevelChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onCopyFiltered: () -> Unit,
    onOpenSave: () -> Unit,
    onSelectEntry: (LogcatEntry) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current
    val buffers = remember { LogcatBuffer.entries }
    val levels = remember { LogcatLevel.entries }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Search + Live button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LynxSearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = bi(isEn, "Cari tag, pesan, PID...", "Search tag, message, PID..."),
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(
                onClick = onToggleLive,
                shape = RoundedCornerShape(14.dp),
                colors = if (isLive) {
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = cs.errorContainer,
                        contentColor = cs.onErrorContainer
                    )
                } else ButtonDefaults.filledTonalButtonColors(),
                modifier = Modifier.heightIn(min = 52.dp)
            ) {
                Text(
                    if (isLive) bi(isEn, "Jeda", "Pause") else "Live",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        // Quick toggle chips row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .guardParentPagerSwipe()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactSelectableChip(
                label = bi(isEn, "Filter lanjutan", "More filters") + if (exclude.isNotBlank() || appFilter != "ALL") " •" else "",
                selected = showAdv,
                onClick = onToggleAdv,
                icon = Icons.Rounded.Tune
            )
            CompactSelectableChip(
                label = bi(isEn, "Tanda (${pinKeys.size})", "Pins (${pinKeys.size})"),
                selected = onlyPins,
                onClick = onToggleOnlyPins,
                icon = Icons.Rounded.BookmarkBorder
            )
            CompactSelectableChip(
                label = if (wrapLines) bi(isEn, "Wrap", "Wrap") else bi(isEn, "Baris penuh", "Wide"),
                selected = !wrapLines,
                onClick = onToggleWrap
            )
            CompactSelectableChip(
                label = bi(isEn, "Segarkan", "Refresh"),
                selected = false,
                onClick = onRefresh,
                icon = Icons.Rounded.Refresh
            )
        }

        // Advanced filter drawer
        if (showAdv) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(0.6.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = exclude,
                        onValueChange = onExcludeChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                bi(isEn, "Kecualikan kata (mis. Choreographer|Vulkan)...", "Exclude words (e.g. Choreographer|Vulkan)..."),
                                fontSize = 12.sp
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = cs.surfaceContainer,
                            unfocusedContainerColor = cs.surfaceContainer,
                            focusedBorderColor = cs.primary,
                            unfocusedBorderColor = cs.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .guardParentPagerSwipe(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item(key = "app_all") {
                            CompactSelectableChip(
                                label = bi(isEn, "Semua app", "All apps"),
                                selected = appFilter == "ALL",
                                onClick = { onAppFilterChange("ALL") }
                            )
                        }
                        items(appChips, key = { it }) { pkg ->
                            val selected = appFilter == pkg
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
                                border = BorderStroke(0.8.dp, if (selected) cs.primary else cs.outlineVariant),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onAppFilterChange(if (selected) "ALL" else pkg) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AppIconImage(
                                        packageName = pkg,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                    Text(
                                        pkg.substringAfterLast('.'),
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7 Buffer chips (All + 6 buffers)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .guardParentPagerSwipe(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(buffers, key = { it.key }) { buf ->
                CompactSelectableChip(
                    label = if (isEn) buf.labelEn else buf.labelId,
                    selected = bufferKey == buf.key,
                    onClick = { onBufferChange(buf.key) }
                )
            }
        }

        // Level segmented strip (V+ .. F+)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = cs.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(3.dp)) {
                levels.forEach { lvl ->
                    val active = levelLetter == lvl.letter
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (active) cs.surface else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onLevelChange(lvl.letter) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "${lvl.letter}+",
                                color = if (active) cs.primary else cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Monospace terminal card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cs.surfaceContainerLowest,
            border = BorderStroke(0.8.dp, cs.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 220.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cs.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isLive) {
                            bi(isEn, "LIVE USEC (auto-jeda)", "LIVE USEC (auto-pause)")
                        } else {
                            "USEC (${entries.size}/$totalCount)"
                        },
                        color = cs.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = onCopyFiltered) {
                        Text(bi(isEn, "Salin", "Copy"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onOpenSave) {
                        Text(bi(isEn, "Simpan", "Save"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                when {
                    isLoading && entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                    }
                    entries.isEmpty() -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            bi(isEn, "Tidak ada baris yang cocok dengan filter.", "No matching lines."),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    wrapLines -> LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        itemsIndexed(entries, key = { _, it -> it.id }) { _, entry ->
                            LogcatRowItem(
                                entry = entry,
                                isPinned = "${entry.timestampUsec}|${entry.tag}|${entry.pid}" in pinKeys,
                                isDark = isDark,
                                wrap = true,
                                onClick = { onSelectEntry(entry) }
                            )
                        }
                    }
                    else -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .guardParentPagerSwipe()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .width(1040.dp)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            itemsIndexed(entries, key = { _, it -> it.id }) { _, entry ->
                                LogcatRowItem(
                                    entry = entry,
                                    isPinned = "${entry.timestampUsec}|${entry.tag}|${entry.pid}" in pinKeys,
                                    isDark = isDark,
                                    wrap = false,
                                    onClick = { onSelectEntry(entry) }
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp).navigationBarsPadding())
    }
}

@Composable
private fun LogcatRowItem(
    entry: LogcatEntry,
    isPinned: Boolean,
    isDark: Boolean,
    wrap: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val textColor = when (entry.level) {
        "E", "F", "A" -> cs.error
        "W" -> sem.warn
        "I" -> sem.safe
        "D" -> cs.onSurface // Always high contrast in both light & dark modes!
        else -> cs.onSurfaceVariant.copy(alpha = if (isDark) 0.85f else 0.92f)
    }
    val rowBg = if (isPinned) sem.warnContainer.copy(alpha = 0.28f) else Color.Transparent
    val shortTs = entry.timestampUsec.substringAfter(' ').ifBlank { entry.timestampUsec }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Text(
            text = "${if (isPinned) "★ " else ""}$shortTs ${entry.level}/${entry.tag}(${entry.pid}): ${entry.message}",
            color = textColor,
            fontSize = 10.6.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 14.5.sp,
            softWrap = wrap,
            maxLines = if (wrap) Int.MAX_VALUE else 1
        )
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f), thickness = 0.5.dp)
    }
}

// ── TAB 4: KERNEL & LYNX ─────────────────────────────────────────────────────

@Composable
private fun KernelAndLynxTabContent(
    isEn: Boolean,
    subTabKey: String,
    onSubTabChange: (String) -> Unit,
    dmesgEntries: List<DmesgEntry>,
    dmesgLoading: Boolean,
    dmesgLive: Boolean,
    dmesgQuery: String,
    dmesgWallClock: Boolean,
    onDmesgQueryChange: (String, Boolean) -> Unit,
    onDmesgToggleLive: () -> Unit,
    onDmesgToggleWallClock: () -> Unit,
    onDmesgRefresh: () -> Unit,
    onDmesgCopy: () -> Unit,
    health: KernelHealthBundle?,
    healthLoading: Boolean,
    onHealthRefresh: () -> Unit,
    nativeStatus: com.noir.lynx.data.NativeEngineStatus?,
    lynxSources: List<LynxLogSource>,
    selectedLynxPath: String,
    lynxLines: List<String>,
    lynxFilter: String,
    lynxLoading: Boolean,
    onLynxSourceSelect: (String) -> Unit,
    onLynxFilterChange: (String) -> Unit,
    onLynxRefresh: () -> Unit,
    onLynxCopy: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val subTabs = remember { KernelSubTab.entries }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Sub-tab chips strip
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .guardParentPagerSwipe(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(subTabs, key = { it.key }) { sub ->
                CompactSelectableChip(
                    label = if (isEn) sub.labelEn else sub.labelId,
                    selected = subTabKey == sub.key,
                    onClick = { onSubTabChange(sub.key) }
                )
            }
        }

        when (subTabKey) {
            KernelSubTab.DMESG.key -> {
                val presets = remember(isEn) {
                    listOf(
                        "cpu" to "CPU",
                        "kgsl|gpu|mali" to "GPU",
                        "thermal|temp" to bi(isEn, "Suhu", "Thermal"),
                        "battery|charger" to bi(isEn, "Baterai", "Battery"),
                        "avc|err|warn|fault|panic" to "Warning"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LynxSearchField(
                        value = dmesgQuery,
                        onValueChange = { onDmesgQueryChange(it, it.contains('|')) },
                        placeholder = bi(isEn, "Cari atau regex (mis. thermal|avc)...", "Search or regex (e.g. thermal|avc)..."),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onDmesgToggleLive,
                        shape = RoundedCornerShape(14.dp),
                        colors = if (dmesgLive) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = cs.errorContainer,
                                contentColor = cs.onErrorContainer
                            )
                        } else ButtonDefaults.filledTonalButtonColors(),
                        modifier = Modifier.heightIn(min = 52.dp)
                    ) {
                        Text(if (dmesgLive) bi(isEn, "Jeda", "Pause") else "Live", fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LazyRow(
                        modifier = Modifier
                            .weight(1f)
                            .guardParentPagerSwipe(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(presets, key = { it.first }) { (pattern, label) ->
                            val selected = dmesgQuery == pattern
                            CompactSelectableChip(
                                label = label,
                                selected = selected,
                                onClick = {
                                    if (selected) onDmesgQueryChange("", false)
                                    else onDmesgQueryChange(pattern, true)
                                }
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.primaryContainer,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onDmesgToggleWallClock)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (dmesgWallClock) bi(isEn, "Jam nyata", "Clock") else bi(isEn, "Detik boot", "Uptime"),
                                color = cs.onPrimaryContainer,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerLowest,
                    border = BorderStroke(0.8.dp, cs.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = 220.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(cs.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (dmesgLive) "DMESG LIVE" else "DMESG (${dmesgEntries.size})",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = onDmesgCopy) {
                                    Text(bi(isEn, "Salin", "Copy"), fontSize = 12.sp)
                                }
                                IconButton(onClick = onDmesgRefresh, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.Refresh, bi(isEn, "Segarkan", "Refresh"), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (dmesgLoading && dmesgEntries.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                            }
                        } else if (dmesgEntries.isEmpty()) {
                            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    bi(isEn, "Tidak ada entri dmesg yang cocok.", "No matching dmesg entries."),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .guardParentPagerSwipe()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .width(1040.dp)
                                        .padding(10.dp)
                                ) {
                                    itemsIndexed(dmesgEntries, key = { i, _ -> "dm_$i" }) { _, item ->
                                        val c = when (item.severity) {
                                            "err" -> cs.error
                                            "warn" -> sem.warn
                                            "ok" -> sem.safe
                                            "pri" -> cs.primary
                                            else -> cs.onSurface
                                        }
                                        val ts = if (dmesgWallClock) item.wallTime else item.bootTime
                                        Text(
                                            text = "[$ts] ${item.body}",
                                            color = c,
                                            fontSize = 10.8.sp,
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 15.sp,
                                            softWrap = false,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp).navigationBarsPadding())
            }

            KernelSubTab.SELINUX_LMK.key -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "psi_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(0.6.dp, cs.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        bi(isEn, "Tekanan sistem (PSI · rata-rata 10 dtk)", "System pressure (PSI · 10s avg)"),
                                        color = cs.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = onHealthRefresh, modifier = Modifier.size(44.dp)) {
                                        Icon(Icons.Rounded.Refresh, bi(isEn, "Segarkan", "Refresh"), modifier = Modifier.size(18.dp))
                                    }
                                }
                                val psi = health?.psi
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PsiTile("CPU", psi?.cpuAvg10 ?: "-", (psi?.cpuSome ?: 0f) > 10f, Modifier.weight(1f))
                                    PsiTile(bi(isEn, "Memori", "Memory"), psi?.memAvg10 ?: "-", (psi?.memSome ?: 0f) > 10f, Modifier.weight(1f))
                                    PsiTile("I/O", psi?.ioAvg10 ?: "-", (psi?.ioSome ?: 0f) > 10f, Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    item(key = "avc_hdr") {
                        Text(
                            bi(isEn, "Penolakan SELinux (avc: denied)", "SELinux denials (avc: denied)"),
                            color = cs.onSurface,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    item(key = "avc_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(0.6.dp, cs.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val denials = health?.selinuxDenials.orEmpty()
                            when {
                                healthLoading && health == null -> Box(
                                    Modifier.fillMaxWidth().padding(20.dp),
                                    contentAlignment = Alignment.Center
                                ) { CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp)) }
                                denials.isEmpty() -> Text(
                                    bi(isEn, "Tidak ada penolakan SELinux terbaru.", "No recent SELinux denials."),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                                else -> Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    denials.forEachIndexed { idx, d ->
                                        if (idx > 0) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "${d.sourceContext} → ${d.targetContext}",
                                                    color = cs.onSurface,
                                                    fontSize = 11.2.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = sem.warnContainer.copy(alpha = 0.6f)
                                                ) {
                                                    Text(
                                                        "×${d.count}",
                                                        color = sem.onWarnContainer,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                "${d.targetClass} { ${d.permissions} } · ${d.hint}",
                                                color = cs.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "lmk_hdr") {
                        Text(
                            bi(isEn, "Aplikasi ditutup karena RAM (LMK / OOM)", "Low-memory kills (LMK / OOM)"),
                            color = cs.onSurface,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    item(key = "lmk_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(0.6.dp, cs.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val kills = health?.lmkKills.orEmpty()
                            if (kills.isEmpty()) {
                                Text(
                                    bi(isEn, "Tidak ada catatan LMK/OOM terbaru.", "No recent LMK/OOM kills."),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            } else {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    kills.forEachIndexed { idx, k ->
                                        if (idx > 0) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AppIconImage(
                                                packageName = k.packageName,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(k.appName, color = cs.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                                Text("${k.timestamp} · ${k.reason}", color = cs.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = cs.errorContainer.copy(alpha = 0.65f)
                                            ) {
                                                Text(
                                                    k.rssLabel,
                                                    color = cs.onErrorContainer,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
                }
            }

            KernelSubTab.HARDWARE.key -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val events = health?.hardwareEvents.orEmpty()
                    if (healthLoading && health == null) {
                        item {
                            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                            }
                        }
                    } else if (events.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = bi(isEn, "Tidak ada event hardware", "No hardware events"),
                                body = bi(isEn, "Belum ada event termal, GPU, baterai, atau storage terbaru di dmesg.", "No recent thermal, GPU, battery, or storage events in dmesg.")
                            )
                        }
                    } else {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cs.surfaceContainerLow,
                                border = BorderStroke(0.6.dp, cs.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    events.forEachIndexed { idx, ev ->
                                        if (idx > 0) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                                        val c = when (ev.severity) {
                                            "err" -> cs.error
                                            "warn" -> sem.warn
                                            "ok" -> sem.safe
                                            else -> cs.primary
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(7.dp),
                                                color = c.copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    ev.category,
                                                    color = c,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(ev.message, color = cs.onSurface, fontSize = 11.8.sp, lineHeight = 16.sp)
                                                Text(ev.timestamp, color = cs.onSurfaceVariant, fontSize = 10.2.sp, fontFamily = FontFamily.Monospace)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
                }
            }

            KernelSubTab.LYNX_ENGINE.key -> {
                val filters = remember(isEn) {
                    listOf(
                        "ALL" to bi(isEn, "Semua", "All"),
                        "ERRORS" to "Error",
                        "PROFILE" to bi(isEn, "Profil", "Profile"),
                        "CHARGING" to bi(isEn, "Daya", "Power")
                    )
                }
                val running = nativeStatus?.daemonRunning == true

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(0.6.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                bi(isEn, "Mesin Lynx (lynxd)", "Lynx engine (lynxd)"),
                                color = cs.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "PID ${nativeStatus?.daemonPid ?: "-"} · ${nativeStatus?.activeProfile?.uppercase(Locale.ROOT) ?: "STANDBY"}",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = if (running) sem.safeContainer else cs.surfaceContainerHigh
                            ) {
                                Text(
                                    if (running) bi(isEn, "Aktif", "Active") else "Standby",
                                    color = if (running) sem.onSafeContainer else cs.onSurfaceVariant,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            IconButton(onClick = onLynxCopy, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Rounded.ContentCopy, bi(isEn, "Salin", "Copy"), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = onLynxRefresh, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Rounded.Refresh, bi(isEn, "Segarkan", "Refresh"), modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }

                if (lynxSources.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .guardParentPagerSwipe(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(lynxSources, key = { it.path }) { src ->
                            CompactSelectableChip(
                                label = src.displayName,
                                selected = selectedLynxPath == src.path,
                                onClick = { onLynxSourceSelect(src.path) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filters.forEach { (key, label) ->
                        val sel = lynxFilter == key
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) cs.primaryContainer else cs.surfaceContainerHigh,
                            border = BorderStroke(0.8.dp, if (sel) cs.primary else cs.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onLynxFilterChange(key) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    label,
                                    color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerLowest,
                    border = BorderStroke(0.8.dp, cs.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = 220.dp)
                ) {
                    if (lynxLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                        }
                    } else if (lynxLines.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text(
                                bi(isEn, "Tidak ada baris untuk filter ini.", "No lines for this filter."),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .guardParentPagerSwipe()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .width(960.dp)
                                    .padding(10.dp)
                            ) {
                                itemsIndexed(lynxLines, key = { i, _ -> "lx_$i" }) { _, line ->
                                    val c = when {
                                        line.contains("error", true) || line.contains("fail", true) -> cs.error
                                        line.contains("warn", true) -> sem.warn
                                        line.contains("profile", true) || line.contains("commit", true) -> cs.primary
                                        line.contains("telemetr", true) || line.contains("charg", true) -> sem.safe
                                        else -> cs.onSurface
                                    }
                                    Text(
                                        text = line,
                                        color = c,
                                        fontSize = 10.8.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 15.sp,
                                        softWrap = false,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp).navigationBarsPadding())
            }
        }
    }
}

// ── Shared Clean M3 Primitives ───────────────────────────────────────────────

@Composable
private fun CompactSelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
        border = BorderStroke(0.8.dp, if (selected) cs.primary else cs.outlineVariant),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                fontSize = 11.8.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PsiTile(label: String, value: String, isHigh: Boolean, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val accent = if (isHigh) sem.warn else sem.safe
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isHigh) sem.warnContainer.copy(alpha = 0.25f) else sem.safeContainer.copy(alpha = 0.2f),
        border = BorderStroke(0.6.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 11.sp)
            Text(value, color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun InfoKvRow(label: String, value: String, valueColor: Color? = null, mono: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(end = 12.dp))
        Text(
            text = value,
            color = valueColor ?: cs.onSurface,
            fontSize = if (mono) 10.8.sp else 12.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun GuideSection(title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(body, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun EmptyStateCard(title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(0.6.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 26.dp, horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(body, color = cs.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}
