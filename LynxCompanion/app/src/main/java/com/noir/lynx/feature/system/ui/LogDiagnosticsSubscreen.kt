package com.noir.lynx.feature.system.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.system.model.AndroidCrashIncident
import com.noir.lynx.feature.system.model.LogCategoryTab
import com.noir.lynx.ui.*
import kotlinx.coroutines.launch

/**
 * LogDiagnosticsSubscreen — Pusat Log & Forensik Sistem.
 * Menggunakan LynxSubscreenTopBar, LynxSegmentedTabRow, virtualisasi LazyColumn,
 * tata letak adaptif landscape/portrait, dan umpan balik Snackbar terpadu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogDiagnosticsSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onBack: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val snackbarHostState = LocalLynxSnackbar.current
    val coroutineScope = rememberCoroutineScope()
    val diagState = uiState.diagnosticHubState
    val tabs = remember { LogCategoryTab.values().toList() }

    fun copyAndNotify(text: String, feedbackMsg: String) {
        if (text.isBlank()) {
            coroutineScope.launch {
                snackbarHostState?.showSnackbar(localizeUiText(context, "Belum ada log untuk disalin"))
            }
            return
        }
        coroutineScope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("diagnostics_log", text)))
            snackbarHostState?.showSnackbar(localizeUiText(context, feedbackMsg))
        }
    }

    LaunchedEffect(Unit) {
        val alreadyLoaded = when (diagState.selectedTab) {
            LogCategoryTab.KERNEL_PANIC -> diagState.kernelPanic.fullLog.isNotEmpty()
            LogCategoryTab.ANDROID_CRASH -> diagState.androidCrashes.incidents.isNotEmpty()
            LogCategoryTab.LYNX_DAEMON -> diagState.lynxDaemon.logs.isNotEmpty()
            LogCategoryTab.LIVE_DMESG -> uiState.dmesgState.logs.isNotEmpty()
        }
        if (!alreadyLoaded) {
            viewModel.selectDiagnosticTab(diagState.selectedTab)
        }
    }

    Scaffold(
        containerColor = BgDeepOled,
        topBar = {
            LynxSubscreenTopBar(
                title = "Pusat Log & Forensik",
                subtitle = "Panic, Crash, Daemon & Dmesg",
                onBack = onBack,
                backContentDescription = "Kembali",
                categoryIcon = Icons.Default.Terminal,
                categoryAccent = primary,
                includeStatusBarPadding = true,
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.copyQuickDiagnosticSummary(context)
                            coroutineScope.launch {
                                snackbarHostState?.showSnackbar(localizeUiText(context, "Ringkasan diagnostik disalin ke papan klip"))
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = localizedUiText("Salin Ringkasan"),
                            tint = primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.exportDiagnosticZip(context) },
                        enabled = !diagState.isExportingZip,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (diagState.isExportingZip) {
                            CircularProgressIndicator(
                                color = primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = localizedUiText("Ekspor Laporan ZIP"),
                                tint = primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val tabItems = remember(tabs) {
                tabs.map { tab ->
                    LynxTabItem(
                        label = tab.title,
                        icon = when (tab) {
                            LogCategoryTab.KERNEL_PANIC -> Icons.Default.Warning
                            LogCategoryTab.ANDROID_CRASH -> Icons.Default.BugReport
                            LogCategoryTab.LYNX_DAEMON -> Icons.Default.Memory
                            LogCategoryTab.LIVE_DMESG -> Icons.Default.Terminal
                        }
                    )
                }
            }

            LynxTabPager(
                pageCount = tabs.size,
                selectedPage = diagState.selectedTab.ordinal,
                onPageSelected = { page ->
                    val targetTab = tabs.getOrNull(page) ?: return@LynxTabPager
                    if (targetTab != diagState.selectedTab) {
                        viewModel.selectDiagnosticTab(targetTab)
                    }
                },
                modifier = Modifier.fillMaxSize(),
                tabRow = { activePage, onSelectPage ->
                    LynxSegmentedTabRow(
                        tabs = tabItems,
                        selectedIndex = activePage.coerceIn(0, tabs.lastIndex),
                        onSelect = onSelectPage
                    )
                }
            ) { page ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    when (tabs.getOrElse(page) { LogCategoryTab.KERNEL_PANIC }) {
                        LogCategoryTab.KERNEL_PANIC -> KernelPanicTabContent(
                            panic = diagState.kernelPanic,
                            onRefresh = { viewModel.loadKernelPanicDetails() },
                            onCopy = {
                                copyAndNotify(
                                    diagState.kernelPanic.fullLog,
                                    "Log Kernel Panic disalin ke papan klip"
                                )
                            }
                        )
                        LogCategoryTab.ANDROID_CRASH -> AndroidCrashTabContent(
                            crashState = diagState.androidCrashes,
                            onRefresh = { viewModel.loadAndroidCrashes() },
                            onSelectIncident = { viewModel.selectAndroidCrashIncident(it) }
                        )
                        LogCategoryTab.LYNX_DAEMON -> LynxDaemonTabContent(
                            daemonState = diagState.lynxDaemon,
                            nativeStatus = uiState.nativeStatus,
                            onFilterChange = { viewModel.loadLynxDaemonLogs(it) },
                            onRefresh = { viewModel.loadLynxDaemonLogs(diagState.lynxDaemon.filter) },
                            onCopy = {
                                copyAndNotify(
                                    diagState.lynxDaemon.logs.joinToString("\n"),
                                    "Log Lynx Daemon disalin ke papan klip"
                                )
                            }
                        )
                        LogCategoryTab.LIVE_DMESG -> LiveDmesgTabContent(
                            dmesgState = uiState.dmesgState,
                            onLoadLogs = { viewModel.loadDmesgLog(it) },
                            onCopy = {
                                copyAndNotify(
                                    uiState.dmesgState.logs.joinToString("\n"),
                                    "Log Live Dmesg disalin ke papan klip"
                                )
                            }
                        )
                    }
                }
            }

            // ── MODAL SHEET FOR CRASH DETAIL INCIDENT ────────────────────────
            diagState.androidCrashes.selectedIncident?.let { incident ->
                val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
                val crashLines = remember(incident.fullLog) { incident.fullLog.lines() }

                LynxModalBottomSheet(
                    title = incident.packageName,
                    subtitle = "${incident.tag} • ${incident.timestamp}",
                    onDismiss = { viewModel.selectAndroidCrashIncident(null) },
                    scrollableBody = false
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "JEJAK STACK TRACE",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = {
                                copyAndNotify(
                                    incident.fullLog,
                                    "Stack trace crash disalin ke papan klip"
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, primary.copy(alpha = 0.45f)),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Salin Stack Trace", color = primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = screenHeightDp * 0.52f)
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            itemsIndexed(crashLines) { _, line ->
                                Text(
                                    text = line,
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 15.5.sp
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
private fun KernelPanicTabContent(
    panic: com.noir.lynx.feature.system.model.KernelPanicDetails,
    onRefresh: () -> Unit,
    onCopy: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    var showRawBuffer by rememberSaveable { mutableStateOf(false) }
    val showTerminal = showRawBuffer || panic.isAbnormalReboot
    val rawLines = remember(panic.fullLog) {
        if (panic.fullLog.isBlank()) emptyList() else panic.fullLog.lines()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        item(key = "panic_status_card") {
            if (panic.isAbnormalReboot) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SemanticDanger.copy(alpha = 0.10f),
                    border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Icon(Icons.Default.Warning, null, tint = SemanticDanger, modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        "TERDETEKSI REBOOT TIDAK WAJAR / KERNEL PANIC",
                                        color = SemanticDanger,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        "Boot Reason: ${panic.bootReason.ifBlank { "Unknown" }}",
                                        color = TextSecondary,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Refresh, localizedUiText("Segarkan"), tint = SemanticDanger, modifier = Modifier.size(20.dp))
                            }
                        }

                        if (panic.panicSignature.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    panic.panicSignature,
                                    color = SemanticDanger,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, SemanticSafe.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, null, tint = SemanticSafe, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    "Sistem Boot Normal & Bebas Panic",
                                    color = SemanticSafe,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    "Tidak ada rekaman kernel panic atau crash kernel pada sesi boot terakhir.",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                        IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Refresh, localizedUiText("Segarkan"), tint = SemanticSafe, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        item(key = "panic_metadata_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("METADATA SESI REBOOT TERAKHIR", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Alasan Boot", color = TextSecondary, fontSize = 12.sp)
                        Text(panic.bootReason.ifBlank { "Normal Restart / Power On" }, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    HorizontalDivider(color = BorderSubtle)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Sumber Buffer Log", color = TextSecondary, fontSize = 12.sp)
                        Text(panic.logSource.ifBlank { "Hardware Ground Truth" }, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    HorizontalDivider(color = BorderSubtle)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Status Integritas Kernel", color = TextSecondary, fontSize = 12.sp)
                        Text(
                            if (panic.isAbnormalReboot) "Memerlukan Penyelidikan" else "Stabil & Optimal",
                            color = if (panic.isAbnormalReboot) SemanticDanger else SemanticSafe,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item(key = "panic_toggle_raw") {
            OutlinedButton(
                onClick = { showRawBuffer = !showRawBuffer },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = primary)
            ) {
                Icon(if (showRawBuffer) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (showRawBuffer) "Sembunyikan Buffer Mentah" else "Lihat Buffer Mentah Kmsg / Dropbox",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (showTerminal) {
            item(key = "panic_raw_header") {
                Surface(
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("REKAMAN BUFFER MENTAH (RAW KMSG)", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.ContentCopy, localizedUiText("Salin Log"), tint = primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (panic.isLoading) {
                item(key = "panic_raw_loading") {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            } else if (rawLines.isEmpty()) {
                item(key = "panic_raw_empty") {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Buffer mentah kosong.",
                            color = TextTertiary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(rawLines, key = { idx, _ -> "panic_line_$idx" }) { _, line ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .terminalLineContainer()
                            .padding(horizontal = 12.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = line,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 15.sp
                        )
                    }
                }
                item(key = "panic_raw_footer") {
                    TerminalBottomCap()
                }
            }
        }

        item(key = "panic_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
        }
    }
}

@Composable
private fun AndroidCrashTabContent(
    crashState: com.noir.lynx.feature.system.model.AndroidCrashState,
    onRefresh: () -> Unit,
    onSelectIncident: (AndroidCrashIncident) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    var selectedFilter by rememberSaveable { mutableStateOf("ALL") }

    val filteredIncidents = remember(crashState.incidents, selectedFilter) {
        when (selectedFilter) {
            "ANR" -> crashState.incidents.filter { it.tag.contains("anr", ignoreCase = true) }
            "CRASH" -> crashState.incidents.filter { !it.tag.contains("anr", ignoreCase = true) }
            else -> crashState.incidents
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "crash_header_card") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, if (crashState.incidents.isEmpty()) SemanticSafe.copy(alpha = 0.4f) else BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Icon(
                            if (crashState.incidents.isEmpty()) Icons.Default.CheckCircle else Icons.Default.BugReport,
                            null,
                            tint = if (crashState.incidents.isEmpty()) SemanticSafe else SemanticWarn,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                if (crashState.incidents.isEmpty()) "Semua Aplikasi Berjalan Stabil" else "${crashState.incidents.size} Rekaman Crash / ANR Terdeteksi",
                                color = if (crashState.incidents.isEmpty()) SemanticSafe else TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                if (crashState.incidents.isEmpty()) "Tidak ada laporan force close di Dropbox sistem" else "Laporan error aplikasi dari Android Dropbox",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Default.Refresh,
                            localizedUiText("Segarkan"),
                            tint = if (crashState.incidents.isEmpty()) SemanticSafe else primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (crashState.incidents.isNotEmpty()) {
            item(key = "crash_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val filters = listOf(
                        "ALL" to "Semua (${crashState.incidents.size})",
                        "CRASH" to "Force Close",
                        "ANR" to "ANR (Macet)"
                    )
                    filters.forEach { (key, label) ->
                        val isSel = selectedFilter == key
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) primary.copy(alpha = 0.12f) else BgElevated,
                            border = BorderStroke(0.8.dp, if (isSel) primary else BorderSubtle),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedFilter = key }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (isSel) primary else TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        if (crashState.isLoading) {
            item(key = "crash_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
            }
        } else if (filteredIncidents.isEmpty() && crashState.incidents.isNotEmpty()) {
            item(key = "crash_filter_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Tidak ada insiden yang cocok dengan filter yang dipilih.", color = TextSecondary, fontSize = 12.sp)
                }
            }
        } else if (crashState.incidents.isEmpty()) {
            item(key = "crash_clean_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("MONITOR STABILITAS ANDROID", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Android Dropbox merekam kegagalan eksekusi aplikasi atau watchdog timeout. Saat ini sistem bersih tanpa riwayat crash.",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        } else {
            itemsIndexed(filteredIncidents, key = { index, incident -> "${incident.id}_$index" }) { _, incident ->
                val isAnr = incident.tag.contains("anr", ignoreCase = true)
                val tagColor = if (isAnr) SemanticWarn else SemanticDanger

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectIncident(incident) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = tagColor.copy(alpha = 0.18f),
                            border = BorderStroke(0.8.dp, tagColor.copy(alpha = 0.45f))
                        ) {
                            Text(
                                if (isAnr) "ANR" else "CRASH",
                                color = tagColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                incident.packageName,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                incident.stackTraceSnippet,
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                lineHeight = 15.5.sp,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Text(
                                incident.timestamp,
                                color = TextTertiary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        item(key = "crash_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
        }
    }
}

@Composable
private fun LynxDaemonTabContent(
    daemonState: com.noir.lynx.feature.system.model.LynxDaemonLogState,
    nativeStatus: com.noir.lynx.data.NativeEngineStatus?,
    onFilterChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onCopy: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val filters = remember {
        listOf("ALL" to "Semua", "ERRORS" to "Error", "PROFILE" to "Profil", "CHARGING" to "Charging")
    }

    @Composable
    fun DaemonHeaderAndFilters() {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Icon(Icons.Default.Memory, null, tint = primary, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Mesin Native Daemon (lynxd)", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Profil: ${nativeStatus?.activeProfile?.uppercase() ?: "DORMANT"} • PID: ${nativeStatus?.daemonPid ?: "-"}",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val daemonRunning = nativeStatus?.daemonRunning == true
                        Surface(
                            shape = CircleShape,
                            color = if (daemonRunning) SemanticSafe.copy(alpha = 0.14f) else BgSurfaceLowest,
                            border = BorderStroke(0.8.dp, if (daemonRunning) SemanticSafe.copy(alpha = 0.45f) else BorderSubtle)
                        ) {
                            Text(
                                if (daemonRunning) "AKTIF" else "STANDBY",
                                color = if (daemonRunning) SemanticSafe else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(onClick = onCopy, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.ContentCopy, localizedUiText("Salin Log"), tint = primary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onRefresh, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.Refresh, localizedUiText("Segarkan"), tint = primary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                filters.forEach { (key, label) ->
                    val isSel = daemonState.filter == key
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, if (isSel) primary else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onFilterChange(key) }
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                color = if (isSel) primary else TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < 460.dp

        if (!isCompactHeight) {
            Column(modifier = Modifier.fillMaxSize()) {
                DaemonHeaderAndFilters()
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = 240.dp)
                ) {
                    if (daemonState.isLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        }
                    } else if (daemonState.logs.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Belum ada entri log daemon.", color = TextTertiary, fontSize = 12.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        ) {
                            itemsIndexed(daemonState.logs) { _, line ->
                                DaemonLogLineText(line)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item(key = "daemon_controls") {
                    DaemonHeaderAndFilters()
                    Spacer(Modifier.height(10.dp))
                }
                item(key = "daemon_term_top") {
                    TerminalTopCap("LOG DAEMON")
                }
                if (daemonState.isLoading) {
                    item(key = "daemon_term_loading") {
                        TerminalStatusBox {
                            CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        }
                    }
                } else if (daemonState.logs.isEmpty()) {
                    item(key = "daemon_term_empty") {
                        TerminalStatusBox {
                            Text("Belum ada entri log daemon.", color = TextTertiary, fontSize = 12.sp)
                        }
                    }
                } else {
                    itemsIndexed(daemonState.logs, key = { idx, _ -> "daemon_$idx" }) { _, line ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .terminalLineContainer()
                                .padding(horizontal = 12.dp, vertical = 1.dp)
                        ) {
                            DaemonLogLineText(line)
                        }
                    }
                    item(key = "daemon_term_bottom") {
                        TerminalBottomCap()
                    }
                }
                item(key = "daemon_bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
                }
            }
        }
    }
}

@Composable
private fun DaemonLogLineText(line: String) {
    val primary = MaterialTheme.colorScheme.primary
    val lineColor = when {
        line.contains("error", ignoreCase = true) || line.contains("fail", ignoreCase = true) -> SemanticDanger
        line.contains("warn", ignoreCase = true) -> SemanticWarn
        line.contains("profile", ignoreCase = true) || line.contains("commit", ignoreCase = true) -> primary
        line.contains("telemetr", ignoreCase = true) -> SemanticSafe
        else -> TextPrimary
    }
    Text(
        text = line,
        color = lineColor,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        lineHeight = 15.sp
    )
}

@Composable
private fun LiveDmesgTabContent(
    dmesgState: com.noir.lynx.data.DmesgLogState,
    onLoadLogs: (String) -> Unit,
    onCopy: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    var searchFilter by remember { mutableStateOf(dmesgState.filter) }
    val presets = remember {
        listOf(
            Triple("cpu", "CPU", Icons.Default.Memory),
            Triple("kgsl|gpu|mali", "GPU", Icons.Default.VideogameAsset),
            Triple("thermal|temp", "Suhu", Icons.Default.Thermostat),
            Triple("battery|charger", "Baterai", Icons.Default.BatteryChargingFull),
            Triple("panic|warn|error", "Warning", Icons.Default.Warning)
        )
    }
    val visibleLogs = remember(dmesgState.logs) { dmesgState.logs.takeLast(250) }

    @Composable
    fun DmesgControls() {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LynxSearchField(
                    value = searchFilter,
                    onValueChange = {
                        searchFilter = it
                        onLoadLogs(it)
                    },
                    placeholder = "Filter dmesg (e.g. panic, thermal)...",
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp)
                )
                IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.ContentCopy, localizedUiText("Salin"), tint = primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onLoadLogs(searchFilter) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Refresh, localizedUiText("Segarkan"), tint = primary, modifier = Modifier.size(20.dp))
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(presets) { (query, label, icon) ->
                    val isSel = searchFilter == query
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, if (isSel) primary else BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val next = if (isSel) "" else query
                                searchFilter = next
                                onLoadLogs(next)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSel) primary else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                label,
                                color = if (isSel) primary else TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < 460.dp

        if (!isCompactHeight) {
            Column(modifier = Modifier.fillMaxSize()) {
                DmesgControls()
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = 240.dp)
                ) {
                    if (dmesgState.isLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        }
                    } else if (visibleLogs.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Tidak ada entri dmesg.", color = TextTertiary, fontSize = 12.sp)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        ) {
                            itemsIndexed(visibleLogs) { _, line ->
                                DmesgLogLineText(line)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item(key = "dmesg_controls") {
                    DmesgControls()
                    Spacer(Modifier.height(8.dp))
                }
                item(key = "dmesg_term_top") {
                    TerminalTopCap("LIVE DMESG")
                }
                if (dmesgState.isLoading) {
                    item(key = "dmesg_term_loading") {
                        TerminalStatusBox {
                            CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        }
                    }
                } else if (visibleLogs.isEmpty()) {
                    item(key = "dmesg_term_empty") {
                        TerminalStatusBox {
                            Text("Tidak ada entri dmesg.", color = TextTertiary, fontSize = 12.sp)
                        }
                    }
                } else {
                    itemsIndexed(visibleLogs, key = { idx, _ -> "dmesg_$idx" }) { _, line ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .terminalLineContainer()
                                .padding(horizontal = 12.dp, vertical = 1.dp)
                        ) {
                            DmesgLogLineText(line)
                        }
                    }
                    item(key = "dmesg_term_bottom") {
                        TerminalBottomCap()
                    }
                }
                item(key = "dmesg_bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
                }
            }
        }
    }
}

@Composable
private fun DmesgLogLineText(line: String) {
    val primary = MaterialTheme.colorScheme.primary
    val lineColor = when {
        line.contains("error", ignoreCase = true) || line.contains("panic", ignoreCase = true) || line.contains("fail", ignoreCase = true) -> SemanticDanger
        line.contains("warn", ignoreCase = true) -> SemanticWarn
        line.contains("thermal", ignoreCase = true) -> SemanticDanger
        line.contains("sched", ignoreCase = true) || line.contains("cpu", ignoreCase = true) -> primary
        else -> TextPrimary
    }
    Text(
        text = line,
        color = lineColor,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        lineHeight = 15.sp
    )
}

@Composable
private fun Modifier.terminalLineContainer(): Modifier {
    val bg = BgSurfaceLowest
    val border = BorderSubtle
    return this
        .background(bg)
        .drawBehind {
            val stroke = 0.8.dp.toPx()
            drawLine(border, Offset(0f, 0f), Offset(0f, size.height), stroke)
            drawLine(border, Offset(size.width, 0f), Offset(size.width, size.height), stroke)
        }
}

@Composable
private fun TerminalTopCap(label: String) {
    Surface(
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun TerminalBottomCap() {
    Surface(
        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
    ) {}
}

@Composable
private fun TerminalStatusBox(content: @Composable BoxScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
    }
}
