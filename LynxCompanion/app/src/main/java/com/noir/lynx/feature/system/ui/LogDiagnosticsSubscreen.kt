package com.noir.lynx.feature.system.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.system.model.AndroidCrashIncident
import com.noir.lynx.feature.system.model.LogCategoryTab
import com.noir.lynx.ui.*

/**
 * LogDiagnosticsSubscreen — Pusat Log & Forensik Sistem.
 * Dirancang dengan arsitektur kompak, non-alarmist, dan kepatuhan target sentuh >= 48dp.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogDiagnosticsSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val diagState = uiState.diagnosticHubState
    val tabs = remember { LogCategoryTab.values().toList() }

    LaunchedEffect(Unit) {
        viewModel.selectDiagnosticTab(diagState.selectedTab)
    }

    Scaffold(
        containerColor = BgDeepOled,
        topBar = {
            Surface(
                color = BgCard,
                border = BorderStroke(1.dp, BorderGlass)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    // Header Baris Utama: Tombol Kembali + Judul + Aksi Cepat
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(BgElevated)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Kembali"),
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Pusat Log & Forensik Sistem",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                "Deteksi Crash, Last Kmsg, Dropbox & Daemon",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }

                        // Tombol Aksi: Salin Ringkasan (48dp)
                        IconButton(
                            onClick = { viewModel.copyQuickDiagnosticSummary(context) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Salin Ringkasan"),
                                tint = AccentCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Tombol Aksi: Ekspor Laporan ZIP (48dp)
                        IconButton(
                            onClick = { viewModel.exportDiagnosticZip(context) },
                            enabled = !diagState.isExportingZip,
                            modifier = Modifier.size(48.dp)
                        ) {
                            if (diagState.isExportingZip) {
                                CircularProgressIndicator(color = AccentBlue, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = "Ekspor Laporan ZIP",
                                    tint = AccentBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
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
                    val safePage = activePage.coerceIn(0, tabs.lastIndex)
                    // ── CATEGORY TAB BAR (Swipe-synced ScrollableTabRow) ───
                    ScrollableTabRow(
                        selectedTabIndex = safePage,
                        containerColor = BgCard,
                        contentColor = TextPrimary,
                        edgePadding = 12.dp,
                        indicator = { tabPositions ->
                            if (safePage < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[safePage]),
                                    color = AccentCyan
                                )
                            }
                        },
                        divider = { HorizontalDivider(color = BorderGlass) }
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val isSelected = safePage == index
                            Tab(
                                selected = isSelected,
                                onClick = { onSelectPage(index) },
                                modifier = Modifier.height(48.dp),
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = when (tab) {
                                                LogCategoryTab.KERNEL_PANIC -> Icons.Default.Warning
                                                LogCategoryTab.ANDROID_CRASH -> Icons.Default.BugReport
                                                LogCategoryTab.LYNX_DAEMON -> Icons.Default.Memory
                                                LogCategoryTab.LIVE_DMESG -> Icons.Default.Terminal
                                            },
                                            contentDescription = null,
                                            tint = if (isSelected) AccentCyan else TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = tab.title,
                                            color = if (isSelected) TextPrimary else TextSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            ) { page ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    when (tabs.getOrElse(page) { LogCategoryTab.KERNEL_PANIC }) {
                        LogCategoryTab.KERNEL_PANIC -> KernelPanicTabContent(
                            panic = diagState.kernelPanic,
                            onRefresh = { viewModel.loadKernelPanicDetails() },
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(diagState.kernelPanic.fullLog))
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
                                clipboardManager.setText(AnnotatedString(diagState.lynxDaemon.logs.joinToString("\n")))
                            }
                        )
                        LogCategoryTab.LIVE_DMESG -> LiveDmesgTabContent(
                            dmesgState = uiState.dmesgState,
                            onLoadLogs = { viewModel.loadDmesgLog(it) },
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(uiState.dmesgState.logs.joinToString("\n")))
                            }
                        )
                    }
                }
            }

            // ── MODAL SHEET FOR CRASH DETAIL INCIDENT ────────────────────────
            diagState.androidCrashes.selectedIncident?.let { incident ->
                ModalBottomSheet(
                    onDismissRequest = { viewModel.selectAndroidCrashIncident(null) },
                    containerColor = BgCard,
                    scrimColor = Color.Black.copy(alpha = 0.65f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .padding(bottom = 32.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(incident.packageName, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("${incident.tag} • ${incident.timestamp}", color = AccentOrange, fontSize = 11.5.sp)
                            }
                            IconButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(incident.fullLog))
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, com.noir.lynx.core.locale.localizedUiText("Salin Stack Trace"), tint = AccentCyan, modifier = Modifier.size(20.dp))
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(1.dp, BorderGlass),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                Text(
                                    incident.fullLog,
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 15.sp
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
    var showRawBuffer by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (panic.isAbnormalReboot) {
            // Abnormal Reboot Alert Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF281313),
                border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Icon(Icons.Default.Warning, null, tint = Color(0xFFFF5252), modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    "TERDETEKSI REBOOT TIDAK WAJAR / KERNEL PANIC",
                                    color = Color(0xFFFF5252),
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
                            Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan"), tint = Color(0xFFFF5252), modifier = Modifier.size(20.dp))
                        }
                    }

                    if (panic.panicSignature.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1B0B0B),
                            border = BorderStroke(0.8.dp, Color(0xFFFF5252).copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                panic.panicSignature,
                                color = Color(0xFFFF8A80),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        } else {
            // Peaceful Clean Boot Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0F1E16),
                border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Icon(Icons.Default.CheckCircle, null, tint = AccentGreen, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                "Sistem Boot Normal & Bebas Panic",
                                color = AccentGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                "Tidak ditemukan rekaman kernel panic, ramoops pstore, atau crash kernel pada sesi boot terakhir.",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan"), tint = AccentGreen, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // Metadata Details Card
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderGlass),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("METADATA SESI REBOOT TERAKHIR", color = TextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Alasan Boot (Boot Reason)", color = TextSecondary, fontSize = 11.5.sp)
                    Text(panic.bootReason.ifBlank { "Normal Restart / Power On" }, color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = BorderGlass)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Sumber Buffer Log", color = TextSecondary, fontSize = 11.5.sp)
                    Text(panic.logSource.ifBlank { "Hardware Ground Truth" }, color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = BorderGlass)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Status Integritas Kernel", color = TextSecondary, fontSize = 11.5.sp)
                    Text(
                        if (panic.isAbnormalReboot) "Memerlukan Penyelidikan" else "Stabil & Optimal",
                        color = if (panic.isAbnormalReboot) Color(0xFFFF5252) else AccentGreen,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Collapsible Raw Log Inspector
        OutlinedButton(
            onClick = { showRawBuffer = !showRawBuffer },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(bottom = 8.dp),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(0.8.dp, AccentCyan.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan)
        ) {
            Icon(if (showRawBuffer) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (showRawBuffer) "Sembunyikan Buffer Mentah" else "Lihat Buffer Mentah Kmsg / Dropbox",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (showRawBuffer || panic.isAbnormalReboot) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 380.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BgElevated)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("REKAMAN BUFFER MENTAH (RAW KMSG)", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.ContentCopy, com.noir.lynx.core.locale.localizedUiText("Salin Log"), tint = AccentCyan, modifier = Modifier.size(18.dp))
                        }
                    }

                    if (panic.isLoading) {
                        Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AccentCyan, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = panic.fullLog,
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(135.dp).navigationBarsPadding())
    }
}

@Composable
private fun AndroidCrashTabContent(
    crashState: com.noir.lynx.feature.system.model.AndroidCrashState,
    onRefresh: () -> Unit,
    onSelectIncident: (AndroidCrashIncident) -> Unit
) {
    var selectedFilter by rememberSaveable { mutableStateOf("ALL") }

    val filteredIncidents = remember(crashState.incidents, selectedFilter) {
        when (selectedFilter) {
            "ANR" -> crashState.incidents.filter { it.tag.contains("anr", ignoreCase = true) }
            "CRASH" -> crashState.incidents.filter { !it.tag.contains("anr", ignoreCase = true) }
            else -> crashState.incidents
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header Summary Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (crashState.incidents.isEmpty()) Color(0xFF0F1E16) else BgCard,
            border = BorderStroke(1.dp, if (crashState.incidents.isEmpty()) AccentGreen.copy(alpha = 0.45f) else BorderGlass),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Icon(
                        if (crashState.incidents.isEmpty()) Icons.Default.CheckCircle else Icons.Default.BugReport,
                        null,
                        tint = if (crashState.incidents.isEmpty()) AccentGreen else AccentOrange,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            if (crashState.incidents.isEmpty()) "Semua Aplikasi Berjalan Stabil" else "${crashState.incidents.size} Rekaman Crash / ANR Terdeteksi",
                            color = if (crashState.incidents.isEmpty()) AccentGreen else TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (crashState.incidents.isEmpty()) "Tidak ada laporan force close atau freeze di Dropbox sistem" else "Laporan error aplikasi yang tercatat oleh Android Dropbox",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan"), tint = if (crashState.incidents.isEmpty()) AccentGreen else AccentCyan, modifier = Modifier.size(20.dp))
                }
            }
        }

        if (crashState.incidents.isNotEmpty()) {
            // Filter Chips Row
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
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
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSel) AccentCyan.copy(alpha = 0.2f) else BgElevated,
                        border = BorderStroke(1.dp, if (isSel) AccentCyan else BorderGlass),
                        modifier = Modifier.height(44.dp).clickable { selectedFilter = key }
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                color = if (isSel) AccentCyan else TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        if (crashState.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentCyan, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
        } else if (filteredIncidents.isEmpty() && crashState.incidents.isNotEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Tidak ada insiden yang cocok dengan filter yang dipilih.", color = TextSecondary, fontSize = 12.sp)
            }
        } else if (crashState.incidents.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgCard,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("MONITOR STABILITAS ANDROID", color = AccentGreen, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Android Dropbox berfungsi sebagai perekam sistemik saat terjadi kegagalan eksekusi aplikasi atau watchdog timeout. Saat ini sistem Anda bersih tanpa riwayat crash.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 135.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(filteredIncidents, key = { index, incident -> "${incident.id}_$index" }) { _, incident ->
                    val isAnr = incident.tag.contains("anr", ignoreCase = true)
                    val tagColor = if (isAnr) AccentOrange else Color(0xFFFF5252)

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgElevated,
                        border = BorderStroke(1.dp, BorderGlass),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSelectIncident(incident) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = tagColor.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, tagColor.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    if (isAnr) "ANR (MACET)" else "FORCE CLOSE",
                                    color = tagColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    incident.packageName,
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    incident.stackTraceSnippet,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                Text(
                                    incident.timestamp,
                                    color = TextSecondary.copy(alpha = 0.7f),
                                    fontSize = 9.5.sp,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                item(key = "crash_bottom_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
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
    Column(modifier = Modifier.fillMaxSize()) {
        // Daemon Engine Status Banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderGlass),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Icon(Icons.Default.Memory, null, tint = AccentCyan, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Mesin Native Daemon (lynxd)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Profil: ${nativeStatus?.activeProfile?.uppercase() ?: "DORMANT"} • PID: ${nativeStatus?.daemonPid ?: "-"}",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = AccentGreen.copy(alpha = 0.15f),
                    border = BorderStroke(0.8.dp, AccentGreen.copy(alpha = 0.45f))
                ) {
                    Text(
                        if (nativeStatus?.daemonRunning == true) "BERJALAN AKTIF" else "STANDBY",
                        color = AccentGreen,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // Filter Bar & Action Row
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                val filters = listOf("ALL" to "Semua", "ERRORS" to "Error & Warn", "PROFILE" to "Profil Switch", "CHARGING" to "Charging")
                items(filters) { (key, label) ->
                    val isSel = daemonState.filter == key
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSel) AccentCyan.copy(alpha = 0.2f) else BgElevated,
                        border = BorderStroke(1.dp, if (isSel) AccentCyan else BorderGlass),
                        modifier = Modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).clickable { onFilterChange(key) }
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                color = if (isSel) AccentCyan else TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Row {
                IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.ContentCopy, com.noir.lynx.core.locale.localizedUiText("Salin Log"), tint = AccentCyan, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan"), tint = AccentCyan, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Terminal Log View
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(1.dp, BorderGlass),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            if (daemonState.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentCyan, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)
                ) {
                    daemonState.logs.forEach { line ->
                        val lineColor = when {
                            line.contains("error", ignoreCase = true) || line.contains("fail", ignoreCase = true) -> Color(0xFFFF5252)
                            line.contains("warn", ignoreCase = true) -> AccentOrange
                            line.contains("profile", ignoreCase = true) || line.contains("commit", ignoreCase = true) -> AccentCyan
                            line.contains("telemetr", ignoreCase = true) -> AccentGreen
                            else -> TextPrimary
                        }
                        Text(
                            text = line,
                            color = lineColor,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(135.dp).navigationBarsPadding())
    }
}

@Composable
private fun LiveDmesgTabContent(
    dmesgState: com.noir.lynx.data.DmesgLogState,
    onLoadLogs: (String) -> Unit,
    onCopy: () -> Unit
) {
    var searchFilter by remember { mutableStateOf(dmesgState.filter) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Search bar & Action Buttons
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchFilter,
                onValueChange = {
                    searchFilter = it
                    onLoadLogs(it)
                },
                placeholder = { Text("Filter dmesg (e.g. panic, thermal)...", color = TextSecondary, fontSize = 11.5.sp) },
                trailingIcon = {
                    if (searchFilter.isNotBlank()) {
                        IconButton(onClick = {
                            searchFilter = ""
                            onLoadLogs("")
                        }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, com.noir.lynx.core.locale.localizedUiText("Hapus"), tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                modifier = Modifier.weight(1f).padding(end = 4.dp),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = BorderGlass,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = BgCard,
                    unfocusedContainerColor = BgCard
                )
            )
            IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.ContentCopy, com.noir.lynx.core.locale.localizedUiText("Salin"), tint = AccentCyan, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onLoadLogs(searchFilter) }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan"), tint = AccentCyan, modifier = Modifier.size(20.dp))
            }
        }

        // Quick Filter Preset Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        ) {
            val presets = listOf(
                "cpu" to "⚡ CPU",
                "kgsl|gpu|mali" to "🎮 GPU",
                "thermal|temp" to "🌡️ Suhu",
                "battery|charger" to "🔋 Baterai",
                "panic|warn|error" to "⚠️ Warning"
            )
            items(presets) { (query, label) ->
                val isSel = searchFilter == query
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSel) AccentCyan.copy(alpha = 0.2f) else BgElevated,
                    border = BorderStroke(1.dp, if (isSel) AccentCyan else BorderGlass),
                    modifier = Modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).clickable {
                        searchFilter = query
                        onLoadLogs(query)
                    }
                ) {
                    Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                        Text(
                            label,
                            color = if (isSel) AccentCyan else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Terminal Log View
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(1.dp, BorderGlass),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            if (dmesgState.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentCyan, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)
                ) {
                    dmesgState.logs.takeLast(250).forEach { line ->
                        val lineColor = when {
                            line.contains("error", ignoreCase = true) || line.contains("panic", ignoreCase = true) || line.contains("fail", ignoreCase = true) -> Color(0xFFFF5252)
                            line.contains("warn", ignoreCase = true) -> AccentOrange
                            line.contains("thermal", ignoreCase = true) -> AccentRed
                            line.contains("sched", ignoreCase = true) || line.contains("cpu", ignoreCase = true) -> AccentCyan
                            else -> TextPrimary
                        }
                        Text(
                            text = line,
                            color = lineColor,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(135.dp).navigationBarsPadding())
    }
}
