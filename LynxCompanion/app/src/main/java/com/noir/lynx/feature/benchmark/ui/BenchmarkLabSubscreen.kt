package com.noir.lynx.feature.benchmark.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.benchmark.BenchmarkSessionManager
import com.noir.lynx.feature.benchmark.SavedBenchmarkSession
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.FrametimeCanvasChart
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.feature.gpu.ui.DropAnalysisCard
import com.noir.lynx.feature.gpu.ui.GpuSectionHeader
import com.noir.lynx.feature.gpu.ui.LabRecordCard
import com.noir.lynx.feature.gpu.ui.SessionHistoryList
import com.noir.lynx.feature.gpu.ui.SessionSummaryCard
import com.noir.lynx.ui.*
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * BenchmarkLabSubscreen — Studio Benchmark Frame Pacing & Optimasi Sistem.
 * Menyediakan profiler SurfaceFlinger real-time, suite pemeliharaan storage/RAM,
 * serta riwayat sesi dengan grafik distribusi frametime.
 */
@Composable
fun BenchmarkLabSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onOpenOverlay: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snackbarHostState = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()
    val savedSessions by BenchmarkSessionManager.savedSessions.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedDuration by remember { mutableStateOf(60) }
    var inspectedSession by remember { mutableStateOf<SavedBenchmarkSession?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var sessionToDelete by remember { mutableStateOf<SavedBenchmarkSession?>(null) }
    var showResetStockConfirm by remember { mutableStateOf(false) }
    var showPurgeConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (savedSessions.isEmpty()) BenchmarkSessionManager.loadSessions(context)
        if (uiState.savedLabSessions.isEmpty()) viewModel.refreshSavedLabSessions(context)
    }

    val totalSessionsCount = savedSessions.size + uiState.savedLabSessions.size

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LynxSegmentedTabRow(
            tabs = listOf(
                LynxTabItem("Profiler & Frame Pacing", Icons.Default.Speed),
                LynxTabItem(
                    label = "Suite & Riwayat",
                    icon = Icons.Default.Build,
                    badge = if (totalSessionsCount > 0) "$totalSessionsCount" else null
                )
            ),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it }
        )

        if (selectedTab == 0) {
            // ── 1. Live Hardware Profiler & Benchmark Studio Hero Card ─────
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                LiveBenchmarkStudioHeroCard(
                    uiState = uiState,
                    selectedDuration = selectedDuration,
                    onSelectDuration = { selectedDuration = it },
                    onStartBenchmark = { viewModel.startBenchmark(selectedDuration) },
                    onCancelBenchmark = { viewModel.cancelBenchmark() },
                    onDetectTarget = { viewModel.openBenchmarkDialog() },
                    onOpenOverlay = onOpenOverlay
                )
            }

            // ── 2. Analisis Frame SurfaceFlinger (BLAST Frame Recorder) ───
            GpuSectionHeader(
                title = "Perekam Frame SurfaceFlinger",
                subtitle = "Perekam Frame Pacing, kalkulasi 1% low & analisis drop",
                accentColor = MaterialTheme.colorScheme.primary,
                badge = if (uiState.isLabRecording) "REC" else "PACING"
            )

            LabRecordCard(
                isRecording = uiState.isLabRecording,
                onStartRecording = { viewModel.startLabRecording(it) },
                onStopRecording = { viewModel.stopLabRecording(context) }
            )

            uiState.lastLabReport?.let { report ->
                SessionSummaryCard(
                    report = report,
                    onExportCsv = { viewModel.exportLabReport(context, report) }
                )
                DropAnalysisCard(report = report)
            }
        } else {
            // ── 3. Storage & System Optimization Bento Suite ────────────────
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                SystemOptimizationSuiteCard(
                    uiState = uiState,
                    onRunFstrim = { viewModel.runQuickMaintenance("fstrim") },
                    onRunDropCaches = { showPurgeConfirm = true },
                    onExportDiagnostic = { viewModel.exportDiagnosticZip(context) },
                    onRequestResetStock = { showResetStockConfirm = true }
                )
            }

            // ── 4. Persistent Benchmark & BLAST History Log ───────────────
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                SavedBenchmarkHistoryCard(
                    savedSessions = savedSessions,
                    onInspect = { inspectedSession = it },
                    onDelete = { sessionToDelete = it },
                    onClearAll = { showClearAllConfirm = true }
                )
            }

            SessionHistoryList(
                sessions = uiState.savedLabSessions,
                onSelectSession = { session ->
                    viewModel.selectLabReport(session)
                    selectedTab = 0
                }
            )
        }

        Spacer(Modifier.height(8.dp))
    }

    // ── Inspection Modal Dialog ─────────────────────────────────────────────
    if (inspectedSession != null) {
        BenchmarkSessionDetailDialog(
            session = inspectedSession!!,
            onDismiss = { inspectedSession = null },
            onExport = {
                val ok = BenchmarkSessionManager.exportSavedSessionReport(context, inspectedSession!!)
                if (ok) {
                    scope.launch {
                        snackbarHostState?.showSnackbar(
                            localizeUiText(context, "Laporan benchmark sesi #${inspectedSession!!.sessionNumber} disalin")
                        )
                    }
                }
            }
        )
    }

    // ── Confirmation Dialogs ────────────────────────────────────────────────
    if (showClearAllConfirm) {
        LynxConfirmDialog(
            title = "Bersihkan Seluruh Riwayat?",
            message = "Semua catatan riwayat benchmark (${savedSessions.size} sesi) akan dihapus permanen.",
            confirmLabel = "Bersihkan",
            isDestructive = true,
            icon = Icons.Default.DeleteSweep,
            onConfirm = {
                BenchmarkSessionManager.clearAllSessions(context)
                showClearAllConfirm = false
            },
            onDismiss = { showClearAllConfirm = false }
        )
    }

    if (sessionToDelete != null) {
        val s = sessionToDelete!!
        LynxConfirmDialog(
            title = "Hapus Sesi #${s.sessionNumber}?",
            message = "Catatan sesi #${s.sessionNumber} (${s.appName}, ${String.format(Locale.US, "%.1f", s.averageFps)} FPS, ${s.dateFormatted}) akan dihapus permanen.",
            confirmLabel = "Hapus",
            isDestructive = true,
            icon = Icons.Default.DeleteOutline,
            onConfirm = {
                BenchmarkSessionManager.deleteSession(context, s.id)
                sessionToDelete = null
            },
            onDismiss = { sessionToDelete = null }
        )
    }

    if (showPurgeConfirm) {
        LynxConfirmDialog(
            title = "Bersihkan Memori & Cache?",
            message = "Akan menjalankan pemadatan ZRAM, drop_caches level 3, dan pembersihan log crash sementara.",
            confirmLabel = "Jalankan Purge",
            isDestructive = true,
            icon = Icons.Default.CleaningServices,
            onConfirm = {
                viewModel.runQuickMaintenance("drop_caches")
                showPurgeConfirm = false
            },
            onDismiss = { showPurgeConfirm = false }
        )
    }

    if (showResetStockConfirm) {
        LynxConfirmDialog(
            title = "Reset Kernel ke Bawaan?",
            message = "Semua parameter CPU, GPU, governor, thermal, dan I/O tuning akan dikembalikan ke konfigurasi bawaan OEM.",
            confirmLabel = "Reset Aman",
            isDestructive = false,
            accentColor = SemanticSafe,
            icon = Icons.Default.RestartAlt,
            onConfirm = {
                viewModel.resetKernelToStock()
                showResetStockConfirm = false
            },
            onDismiss = { showResetStockConfirm = false }
        )
    }
}

// ============================================================================
// 1. Live Hardware Profiler & Benchmark Studio Hero Card
// ============================================================================
@Composable
private fun LiveBenchmarkStudioHeroCard(
    uiState: LynxUiState,
    selectedDuration: Int,
    onSelectDuration: (Int) -> Unit,
    onStartBenchmark: () -> Unit,
    onCancelBenchmark: () -> Unit,
    onDetectTarget: () -> Unit,
    onOpenOverlay: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val isRunning = uiState.isBenchmarking
    val result = uiState.benchmarkResult
    val hasTargetPkg = uiState.benchmarkTargetPackage.isNotBlank()
    val targetApp = uiState.benchmarkTargetAppName.ifBlank { "Pilih Aplikasi Target" }
    val targetPkg = if (hasTargetPkg) uiState.benchmarkTargetPackage else "Ketuk untuk memilih paket game atau aplikasi"

    val infiniteTransition = rememberInfiniteTransition(label = "pulse_bench")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_dot_alpha"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, if (isRunning) SemanticWarn.copy(alpha = 0.5f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isRunning) SemanticWarn.copy(alpha = 0.14f) else BgElevated)
                            .border(
                                BorderStroke(0.8.dp, if (isRunning) SemanticWarn.copy(alpha = 0.45f) else BorderSubtle),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            tint = if (isRunning) SemanticWarn else primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "STUDIO PROFILER FRAME PACING",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isRunning) SemanticWarn else TextSecondary,
                            letterSpacing = 0.5.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isRunning) SemanticWarn.copy(alpha = dotAlpha)
                                        else SemanticSafe.copy(alpha = 0.65f)
                                    )
                            )
                            Text(
                                text = if (isRunning) "Merekam Timestamps..." else "Siaga Frame Rate & Jitter",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle)
                ) {
                    Text(
                        text = com.noir.lynx.core.locale.AppLocale.profileBadgeLabel(
                            androidx.compose.ui.platform.LocalContext.current,
                            uiState.state.activeProfile
                        ),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(
                onClick = onDetectTarget,
                shape = RoundedCornerShape(14.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        if (hasTargetPkg) {
                            AppIconImage(
                                packageName = targetPkg,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BgElevated)
                                    .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Gamepad, null, tint = primary, modifier = Modifier.size(20.dp))
                            }
                        }
                        Column {
                            Text(
                                text = targetApp,
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = targetPkg,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Ganti", fontSize = 11.5.sp, color = primary, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Default.ChevronRight, null, tint = primary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (isRunning) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = {
                                    val total = uiState.benchmarkTotalSeconds.coerceAtLeast(1).toFloat()
                                    val cur = uiState.benchmarkProgressSeconds.toFloat()
                                    (1f - (cur / total)).coerceIn(0f, 1f)
                                },
                                modifier = Modifier.size(76.dp),
                                color = SemanticWarn,
                                trackColor = BgElevated,
                                strokeWidth = 5.dp
                            )
                            Text(
                                text = "${uiState.benchmarkProgressSeconds}s",
                                color = TextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Text(
                            text = "Beralihlah ke game dan lakukan rotasi kamera 3D atau gameplay intensif.",
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )

                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onCancelBenchmark()
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SemanticDanger),
                            border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Stop, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Batalkan Pengujian", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (result != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("AVERAGE RENDER FPS", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", result.averageFps)} FPS",
                                    color = when {
                                        result.averageFps >= 50f -> SemanticSafe
                                        result.averageFps >= 35f -> primary
                                        else -> SemanticWarn
                                    },
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("MEDIAN FRAMETIME", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", result.medianFrametimeMs)} ms",
                                    color = TextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        val (verdictText, verdictColor) = when {
                            result.jankyFramesPercent <= 5f -> "Ultra Smooth — Frame Pacing Sangat Stabil" to SemanticSafe
                            result.jankyFramesPercent <= 15f -> "Sangat Baik — Stabilitas Tinggi" to primary
                            else -> "Fluktuasi Moderat — Variasi Terdeteksi" to SemanticWarn
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = verdictColor.copy(alpha = 0.14f),
                            border = BorderStroke(0.6.dp, verdictColor.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = verdictText,
                                color = verdictColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        // Responsive 2x2 Metric Chips Grid
                        val heroChips = listOf(
                            Triple("1% LOW", "${String.format(Locale.US, "%.1f", result.fps1PercentLow)} FPS", TextPrimary),
                            Triple("JITTER", "±${String.format(Locale.US, "%.1f", result.frametimeJitterMs)} ms", TextPrimary),
                            Triple("FRAME JANK", "${result.jankyFramesPercent}%", if (result.jankyFramesPercent > 15f) SemanticWarn else SemanticSafe),
                            Triple("SAMPLED", "${result.sampledFrames}", TextPrimary)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            heroChips.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    pair.forEach { (lbl, value, acc) ->
                                        MetricChip(lbl, value, acc, Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        if (result.frametimes.isNotEmpty()) {
                            Text("DISTRIBUSI FRAMETIME REAL-TIME", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            FrametimeCanvasChart(
                                frametimes = result.frametimes,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(80.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(BgSurfaceLowest)
                                    .padding(4.dp)
                            )
                        }
                    }
                }
            }

            // Duration Picker
            Text("PILIH DURASI PENGUJIAN BENCHMARK", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(10 to "10s", 30 to "30s", 60 to "1 Min", 120 to "2 Min").forEach { (sec, label) ->
                    val isSel = selectedDuration == sec
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) primary.copy(alpha = 0.12f) else BgElevated,
                        border = BorderStroke(0.8.dp, if (isSel) primary else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectDuration(sec)
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSel) primary else TextSecondary,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStartBenchmark()
                    },
                    enabled = !isRunning,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isRunning) "Menguji..." else "Mulai Benchmark",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenOverlay()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, primary.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = primary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Default.PictureInPicture, null, tint = primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Overlay", color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

// ============================================================================
// 2. Storage & System Optimization Bento Suite
// ============================================================================
@Composable
private fun SystemOptimizationSuiteCard(
    uiState: LynxUiState,
    onRunFstrim: () -> Unit,
    onRunDropCaches: () -> Unit,
    onExportDiagnostic: () -> Unit,
    onRequestResetStock: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgElevated)
                        .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Build, null, tint = primary, modifier = Modifier.size(20.dp))
                }
                Column {
                    Text("SUITE PEMELIHARAAN SISTEM", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary, letterSpacing = 0.5.sp)
                    Text("Optimasi I/O Storage, RAM & Kernel", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
            }

            Text(
                text = "Pembersihan cache memori, defragmentasi SQLite, dan pemulihan parameter kernel.",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 16.sp
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OptimizationActionTile(
                    title = "Optimasi SQLite & FSTRIM Storage",
                    subtitle = "Trim blok flash NAND & VACUUM database SQLite",
                    icon = Icons.Default.Storage,
                    accent = primary,
                    buttonText = if (uiState.isMaintenanceExecuting) "Memproses..." else "Jalankan",
                    isLoading = uiState.isMaintenanceExecuting,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRunFstrim()
                    }
                )

                OptimizationActionTile(
                    title = "Pembersihan Memori (CCleaner Purge)",
                    subtitle = "Padatkan ZRAM, drop_caches 3 & bersihkan log crash",
                    icon = Icons.Default.CleaningServices,
                    accent = primary,
                    buttonText = if (uiState.isMaintenanceExecuting) "Memproses..." else "Purge",
                    isLoading = uiState.isMaintenanceExecuting,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRunDropCaches()
                    }
                )

                OptimizationActionTile(
                    title = "Ekspor Laporan Diagnostik (.ZIP)",
                    subtitle = "Kompilasi dmesg, logcat & sysfs ke /sdcard/Lynx/Diagnostics/",
                    icon = Icons.Default.FolderZip,
                    accent = primary,
                    buttonText = if (uiState.diagnosticHubState.isExportingZip) "Mengekspor..." else "Ekspor",
                    isLoading = uiState.diagnosticHubState.isExportingZip,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onExportDiagnostic()
                    }
                )

                OptimizationActionTile(
                    title = "Reset Aman Konfigurasi Kernel",
                    subtitle = "Kembalikan CPU, GPU, governor & I/O ke bawaan OEM",
                    icon = Icons.Default.RestartAlt,
                    accent = primary,
                    buttonText = "Reset",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRequestResetStock()
                    }
                )
            }
        }
    }
}

// ============================================================================
// 3. Persistent Benchmark History Log Card
// ============================================================================
@Composable
private fun SavedBenchmarkHistoryCard(
    savedSessions: List<SavedBenchmarkSession>,
    onInspect: (SavedBenchmarkSession) -> Unit,
    onDelete: (SavedBenchmarkSession) -> Unit,
    onClearAll: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BgElevated)
                            .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.History, null, tint = primary, modifier = Modifier.size(20.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("RIWAYAT SESI BENCHMARK", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary, letterSpacing = 0.5.sp)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderSubtle)
                            ) {
                                Text(
                                    text = "${savedSessions.size} Sesi",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text("Daftar Riwayat Sesi Benchmark", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                }

                if (savedSessions.isNotEmpty()) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClearAll()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = SemanticDanger.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.4f)),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.DeleteSweep, null, tint = SemanticDanger, modifier = Modifier.size(16.dp))
                            Text("Bersihkan", fontSize = 11.5.sp, color = SemanticDanger, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(
                text = "Sesi benchmark tersimpan lokal untuk meninjau analitik dan grafik frametime.",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 16.sp
            )

            if (savedSessions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.HourglassEmpty, null, tint = TextTertiary, modifier = Modifier.size(28.dp))
                        Text("Belum Ada Sesi Benchmark Tersimpan", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        Text(
                            text = "Jalankan benchmark di atas untuk menyimpan hasil pengujian pertama.",
                            fontSize = 11.5.sp,
                            color = TextTertiary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    savedSessions.forEach { session ->
                        SavedBenchmarkItemRow(
                            session = session,
                            onInspect = { onInspect(session) },
                            onDelete = { onDelete(session) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedBenchmarkItemRow(
    session: SavedBenchmarkSession,
    onInspect: () -> Unit,
    onDelete: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val chips = listOf(
        Triple("AVG FPS", "${String.format(Locale.US, "%.1f", session.averageFps)} FPS", primary),
        Triple("1% LOW", "${String.format(Locale.US, "%.1f", session.fps1PercentLow)} FPS", TextPrimary),
        Triple("JITTER", "±${String.format(Locale.US, "%.1f", session.frametimeJitterMs)} ms", TextPrimary),
        Triple("DURASI", "${session.durationSeconds}s", TextPrimary)
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onInspect()
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle)
                    ) {
                        Text(
                            text = "SESI #${session.sessionNumber}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = session.appName,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDelete()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = localizedUiText("Hapus Sesi"),
                        tint = SemanticDanger.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Responsive 2x2 Metric Chips Grid
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chips.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pair.forEach { (lbl, value, acc) ->
                            MetricChip(lbl, value, acc, Modifier.weight(1f))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = session.dateFormatted,
                    fontSize = 11.sp,
                    color = TextTertiary
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Buka Detail", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = primary)
                    Icon(Icons.Default.ChevronRight, null, tint = primary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ============================================================================
// 4. BenchmarkSessionDetailDialog — Inspection Modal
// ============================================================================
@Composable
private fun BenchmarkSessionDetailDialog(
    session: SavedBenchmarkSession,
    onDismiss: () -> Unit,
    onExport: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = BgModalSheet,
            border = BorderStroke(0.8.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.85f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(BgElevated)
                                .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Speed, null, tint = primary, modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text(
                                text = "DETAIL BENCHMARK #${session.sessionNumber}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "${session.appName} • ${session.dateFormatted}",
                                fontSize = 11.sp,
                                color = TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, localizedUiText("Tutup"), tint = TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("PREDIKAT STABILITAS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            Text(session.stabilityGrade, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(session.summary, fontSize = 11.5.sp, color = TextSecondary, lineHeight = 16.sp)
                        }
                    }

                    Text("METRIK ANALITIK SURFACEFLINGER", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextTertiary)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Average FPS", "${String.format(Locale.US, "%.1f", session.averageFps)} FPS", primary, Modifier.weight(1f))
                        MetricTile("1% Low FPS", "${String.format(Locale.US, "%.1f", session.fps1PercentLow)} FPS", TextPrimary, Modifier.weight(1f))
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Median Latency", "${String.format(Locale.US, "%.1f", session.medianFrametimeMs)} ms", TextPrimary, Modifier.weight(1f))
                        MetricTile("Jitter Frametime", "±${String.format(Locale.US, "%.1f", session.frametimeJitterMs)} ms", TextPrimary, Modifier.weight(1f))
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Janky Frames", "${session.jankyFramesCount} (${session.jankyFramesPercent}%)", if (session.jankyFramesPercent > 10f) SemanticDanger else SemanticSafe, Modifier.weight(1f))
                        MetricTile("Total Sample", "${session.sampledFrames} frames", TextSecondary, Modifier.weight(1f))
                    }

                    Text("TELEMETRI HARDWARE SAAT PENGUJIAN", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextTertiary)
                    val hwMetrics = listOf(
                        Triple("CPU Clock", if (session.avgCpuClockMhz > 0) "${session.avgCpuClockMhz} MHz" else "--", TextPrimary),
                        Triple("GPU Load", if (session.avgGpuClockMhz > 0) "${session.avgGpuClockMhz}MHz (${session.avgGpuLoadPct}%)" else "--", TextPrimary),
                        Triple(
                            "Suhu",
                            if (session.avgBatteryTempC > 0f) "${session.avgBatteryTempC}°C" else "--",
                            when {
                                session.avgBatteryTempC >= 43f -> SemanticDanger
                                session.avgBatteryTempC >= 39f -> SemanticWarn
                                else -> TextPrimary
                            }
                        ),
                        Triple("Daya", if (session.avgBatteryWatt > 0f) "${session.avgBatteryWatt}W" else "--", TextPrimary)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        hwMetrics.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { (lbl, valStr, acc) ->
                                    MetricTile(lbl, valStr, acc, Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (session.frametimes.isNotEmpty()) {
                        Text("DISTRIBUSI FRAMETIME LENGKAP", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextTertiary)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgElevated,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                FrametimeCanvasChart(
                                    frametimes = session.frametimes,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(100.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BgSurfaceLowest)
                                        .padding(4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                    ) {
                        Text("Tutup", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExport()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 50.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salin Laporan", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ============================================================================
// Helpers
// ============================================================================
@Composable
private fun MetricChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BgCard,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, fontSize = 11.sp, color = TextTertiary, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(value, color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun OptimizationActionTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    buttonText: String,
    isLoading: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgSurfaceLowest)
                        .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(19.dp))
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text(subtitle, fontSize = 11.sp, color = TextSecondary, lineHeight = 15.sp)
                }
            }

            Surface(
                onClick = onClick,
                enabled = !isLoading,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(0.8.dp, accent.copy(alpha = 0.25f)),
                modifier = Modifier.defaultMinSize(minWidth = 88.dp, minHeight = 48.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = buttonText,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
