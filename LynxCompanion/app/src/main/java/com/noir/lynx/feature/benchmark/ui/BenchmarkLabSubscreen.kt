package com.noir.lynx.feature.benchmark.ui

import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.AppInfo
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxLivePulseDot
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSmoothProgressBar
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.AppIconLoader
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.benchmark.BenchmarkEvent
import com.noir.lynx.feature.benchmark.BenchmarkSessionManager
import com.noir.lynx.feature.benchmark.SavedBenchmarkSession
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.lab.FrameSessionReport
import com.noir.lynx.service.LynxBenchmarkService
import com.noir.lynx.service.LynxFloatingHudService
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.refreshSavedLabSessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private sealed interface BenchSheet {
    data object Guide : BenchSheet
    data object AppPicker : BenchSheet
    data class Metric(val key: String) : BenchSheet
    data class Events(val list: List<BenchmarkEvent>, val subtitle: String) : BenchSheet
    data class SessionDetail(val session: SavedBenchmarkSession) : BenchSheet
    data class SessionReport(val session: SavedBenchmarkSession) : BenchSheet
    data class ConfirmDelete(val session: SavedBenchmarkSession) : BenchSheet
    data object ConfirmClearAll : BenchSheet
}

private fun FrameSessionReport.toSavedCompat(num: Int, en: Boolean): SavedBenchmarkSession {
    val dateFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", if (en) Locale.ENGLISH else Locale.forLanguageTag("id-ID")).format(Date(timestamp))
    val jankPct = if (totalFrames > 0) (jankCount.toFloat() / totalFrames.toFloat()) * 100f else 0f
    return SavedBenchmarkSession(
        id = "legacy_$id",
        sessionNumber = num,
        timestampMs = timestamp,
        dateFormatted = dateFmt,
        appPackage = packageName,
        appName = packageName.substringAfterLast('.').ifBlank { packageName },
        durationSeconds = sessionDurationSec,
        sampledFrames = totalFrames,
        averageFps = avgFps,
        medianFrametimeMs = p50Ms,
        averageFrametimeMs = if (avgFps > 0f) 1000f / avgFps else 0f,
        minFrametimeMs = samples.minOfOrNull { it.frameDurationMs } ?: 0f,
        maxFrametimeMs = samples.maxOfOrNull { it.frameDurationMs } ?: 0f,
        frametimeJitterMs = frameTimeVarianceMs,
        fps1PercentLow = low1PctFps,
        fps01PercentLow = low01PctFps,
        jankyFramesCount = jankCount,
        jankyFramesPercent = jankPct,
        avgCpuClockMhz = 0,
        avgGpuClockMhz = peakGpuMhz,
        avgGpuLoadPct = 0,
        avgBatteryTempC = avgTempC,
        avgBatteryWatt = 0f,
        activeProfile = "",
        frametimes = samples.map { it.frameDurationMs }.takeLast(120),
        stabilityGrade = recommendation.orEmpty(),
        summary = recommendation.orEmpty(),
        mode = "free",
        p50Ms = p50Ms,
        p95Ms = p95Ms,
        p99Ms = p99Ms,
        peakTempC = peakTempC,
        dropEvents = dropEvents.map {
            com.noir.lynx.feature.benchmark.BenchmarkDropEvent(
                offsetSec = it.timeOffsetSec,
                frameTimeMs = it.frameTimeMs,
                source = "Frame",
                cause = it.suspectedCause,
                gpuClockMhz = it.gpuClockMhz,
                gpuLoadPct = it.gpuLoadPct,
                tempC = it.tempC
            )
        },
        recommendation = recommendation.orEmpty()
    )
}

/**
 * BenchmarkLabSubscreen — Unified calm M3 Benchmark & Frame Lab matching tools_full_suite_1to1.html.
 * Zero hardcoded apps/defaults, foreground service surviving game switching & screen-off,
 * 10-file ZIP reports, and clean separation from System Maintenance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BenchmarkLabSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onBack: () -> Unit = {},
    onOpenOverlay: () -> Unit = {},
    onNavigateToMaintenance: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id

    val liveState by BenchmarkSessionManager.liveState.collectAsState()
    val savedSessions by BenchmarkSessionManager.savedSessions.collectAsState()
    val sessionsLoaded by BenchmarkSessionManager.sessionsLoaded.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedMode by remember { mutableStateOf("timed") } // timed | free
    var selectedDuration by remember { mutableIntStateOf(60) }
    var targetApp by remember { mutableStateOf<AppInfo?>(null) } // null = auto-detect
    var techExpanded by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf<BenchSheet?>(null) }
    var isExportingZip by remember { mutableStateOf(false) }
    var isStopping by remember { mutableStateOf(false) }
    var isRefreshingHistory by remember { mutableStateOf(false) }
    var isRefreshingApps by remember { mutableStateOf(false) }

    var installedApps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(false) }
    var appsLoaded by remember { mutableStateOf(false) }
    var appsLoadFailed by remember { mutableStateOf(false) }
    var appsRetryKey by remember { mutableIntStateOf(0) }
    var appQuery by remember { mutableStateOf("") }
    var appFilter by remember { mutableStateOf("all") } // all | game

    fun refreshHistory() {
        if (isRefreshingHistory || liveState.isRunning || isStopping || isExportingZip) return
        isRefreshingHistory = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    withContext(Dispatchers.IO) {
                        BenchmarkSessionManager.loadSessions(context)
                    }
                    viewModel.refreshSavedLabSessions(context)
                    delay(450L)
                }
            } finally {
                isRefreshingHistory = false
            }
        }
    }

    fun refreshAppPicker() {
        if (isRefreshingApps || isLoadingApps || liveState.isRunning || isStopping || isExportingZip) return
        isRefreshingApps = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    val loaded = runCatching {
                        LynxAppCatalog.getApps(context, forceRefresh = true)
                            .filter { it.packageName != context.packageName }
                            .map { AppInfo(packageName = it.packageName, label = it.label, isGame = it.isGame) }
                            .sortedWith(
                                compareByDescending<AppInfo> { it.isGame }
                                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
                            )
                    }
                    loaded.onSuccess {
                        installedApps = it
                        appsLoaded = true
                        appsLoadFailed = false
                    }.onFailure {
                        appsLoadFailed = true
                    }
                }
            } finally {
                isRefreshingApps = false
            }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            BenchmarkSessionManager.loadSessions(context)
        }
        if (uiState.savedLabSessions.isEmpty()) viewModel.refreshSavedLabSessions(context)
    }

    LaunchedEffect(liveState.isRunning) {
        if (!liveState.isRunning) isStopping = false
    }

    LaunchedEffect(activeSheet, appsRetryKey) {
        if (activeSheet is BenchSheet.AppPicker && !appsLoaded && !isLoadingApps) {
            isLoadingApps = true
            appsLoadFailed = false
            val loaded = runCatching {
                LynxAppCatalog.getApps(context, forceRefresh = false)
                    .filter { it.packageName != context.packageName }
                    .map { AppInfo(packageName = it.packageName, label = it.label, isGame = it.isGame) }
                    .sortedWith(compareByDescending<AppInfo> { it.isGame }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            }
            loaded.onSuccess {
                installedApps = it
                appsLoaded = true
            }.onFailure {
                appsLoadFailed = true
            }
            isLoadingApps = false
        }
    }

    // Unified history (new sessions + legacy FrameSessionReport sessions, zero .take(6) truncation!)
    val unifiedSessions = remember(savedSessions, uiState.savedLabSessions, en) {
        val compatLegacy = uiState.savedLabSessions.mapIndexed { idx, rep ->
            rep.toSavedCompat((uiState.savedLabSessions.size - idx).coerceAtLeast(1), en)
        }
        (savedSessions + compatLegacy).sortedByDescending { it.timestampMs }
    }
    val latestSession = unifiedSessions.firstOrNull()

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Lab benchmark & frame", "Benchmark & frame lab"),
            subtitle = L("Uji kelancaran game & frame", "Game smoothness & frame tests"),
            onBack = onBack,
            backContentDescription = L("Kembali ke Alat", "Back to Tools"),
            categoryIcon = Icons.Rounded.ShowChart,
            categoryAccent = cs.primary,
            containerColor = if (isDark) cs.background else cs.surfaceContainerHigh,
            showDivider = isScrolled,
            actions = {
                IconButton(onClick = { activeSheet = BenchSheet.Guide }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, L("Panduan cepat", "Quick guide"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        )

        LynxPullToRefreshBox(
            isRefreshing = isRefreshingHistory,
            onRefresh = { refreshHistory() },
            enabled = selectedTab == 1 && !liveState.isRunning && !isStopping && !isExportingZip && activeSheet == null,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
            // Segmented 2-tab switch
            item(key = "seg_tabs") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDark) cs.surfaceContainerLow else cs.surfaceContainerHighest.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BenchSegTab(
                            label = L("Uji frame", "Frame test"),
                            badge = null,
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        BenchSegTab(
                            label = L("Riwayat", "History"),
                            badge = unifiedSessions.size.takeIf { it > 0 }?.toString(),
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (selectedTab == 0) {
                // Unified Studio Hero Card
                item(key = "studio_hero") {
                    val running = liveState.isRunning
                    SettingsGroupCard {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        L("Uji kelancaran game", "Game smoothness test"),
                                        color = cs.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 2.dp)
                                    ) {
                                        if (running) {
                                            LynxLivePulseDot(
                                                color = if (liveState.mode == "free") cs.error else sem.warn,
                                                size = 7.dp
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(sem.safe)
                                            )
                                        }
                                        Text(
                                            text = when {
                                                running && liveState.mode == "free" -> L("Sedang merekam (bebas)…", "Recording (free)…")
                                                running -> L("Sedang menguji (terjadwal)…", "Testing (timed)…")
                                                else -> L("Siap mengukur", "Ready to measure")
                                            },
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.8.sp
                                        )
                                    }
                                }
                                val profLabel = when (uiState.state.activeProfile.lowercase(Locale.ROOT)) {
                                    "performance", "high" -> L("Performa", "Performance")
                                    "powersave", "battery" -> L("Hemat", "Battery")
                                    "extreme" -> L("Ekstrem", "Extreme")
                                    "", "dormant", "auto" -> L("Otomatis", "Auto")
                                    else -> L("Seimbang", "Balanced")
                                }
                                BenchPill(profLabel, cs.onPrimaryContainer, cs.primaryContainer)
                            }

                            // Non-hardcoded target app picker row
                            val tgtTitle = targetApp?.label?.ifBlank { targetApp?.packageName } ?: L("Deteksi otomatis", "Auto-detect")
                            val tgtSub = targetApp?.packageName ?: L("Pakai aplikasi yang aktif saat mulai uji", "Uses the app open when starting")
                            val tgtGlyph = tgtTitle.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
                            Surface(
                                onClick = { if (!running) activeSheet = BenchSheet.AppPicker },
                                shape = RoundedCornerShape(14.dp),
                                color = settingsControlTrackColor(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(cs.primary.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(tgtGlyph, color = cs.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(tgtTitle, color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            tgtSub,
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            fontFamily = if (targetApp != null) FontFamily.Monospace else FontFamily.Default,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(L("Ganti ›", "Change ›"), color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            // Mode switch (Timed | Free)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = settingsControlTrackColor(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    BenchMiniSeg(
                                        label = L("Terjadwal", "Timed"),
                                        selected = selectedMode == "timed",
                                        enabled = !running,
                                        onClick = { selectedMode = "timed" },
                                        modifier = Modifier.weight(1f)
                                    )
                                    BenchMiniSeg(
                                        label = L("Bebas", "Free"),
                                        selected = selectedMode == "free",
                                        enabled = !running,
                                        onClick = { selectedMode = "free" },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // Duration chips OR live counter
                            if (running) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = settingsControlTrackColor(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            LynxLivePulseDot(
                                                color = if (liveState.mode == "free") cs.error else sem.warn,
                                                size = 7.dp
                                            )
                                            Text(
                                                text = if (liveState.mode == "free") {
                                                    L("Sedang merekam (tetap aktif saat layar mati)", "Recording (stays active with screen off)")
                                                } else {
                                                    L("Sisa waktu pengujian", "Remaining time")
                                                },
                                                color = cs.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Text(
                                            text = if (liveState.mode == "free") {
                                                BenchmarkSessionManager.formatDuration(liveState.elapsedSeconds)
                                            } else {
                                                if (en) "${liveState.remainingSeconds}s" else "${liveState.remainingSeconds} dtk"
                                            },
                                            color = if (liveState.mode == "free") cs.error else sem.warn,
                                            fontSize = 30.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        if (liveState.mode == "timed" && liveState.durationSeconds > 0) {
                                            val prog = ((liveState.durationSeconds - liveState.remainingSeconds).toFloat() / liveState.durationSeconds.toFloat())
                                                .coerceIn(0f, 1f)
                                            LynxSmoothProgressBar(
                                                progress = prog,
                                                color = sem.warn,
                                                trackColor = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest,
                                                height = 5.dp,
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                                            )
                                        }
                                        val evLabel = if (en) {
                                            "${liveState.liveEventsCount} ${if (liveState.liveEventsCount == 1) "event" else "events"}"
                                        } else {
                                            "${liveState.liveEventsCount} kejadian"
                                        }
                                        Text(
                                            text = listOfNotNull(
                                                if (liveState.liveFps > 0f) String.format(Locale.US, "%.0f FPS", liveState.liveFps) else null,
                                                if (liveState.liveTempC > 0f) String.format(Locale.US, "%.1f°C", liveState.liveTempC) else null,
                                                evLabel
                                            ).joinToString(" · "),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            } else if (selectedMode == "timed") {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(10 to L("10 dtk", "10s"), 30 to L("30 dtk", "30s"), 60 to L("1 mnt", "1 min"), 120 to L("2 mnt", "2 min")).forEach { (sec, lbl) ->
                                        val sel = selectedDuration == sec
                                        Surface(
                                            onClick = { selectedDuration = sec },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (sel) cs.primaryContainer else settingsControlTrackColor(),
                                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    lbl,
                                                    color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = settingsControlTrackColor(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(L("Mulai & hentikan kapan saja", "Start & stop anytime"), color = cs.onSurfaceVariant, fontSize = 11.sp)
                                        Text("00:00", color = cs.onSurface, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                                    }
                                }
                            }

                            // Primary action + Overlay
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (running) {
                                            if (!isStopping) {
                                                isStopping = true
                                                LynxBenchmarkService.stop(context, save = true)
                                                Toast.makeText(context, L("Menyimpan sesi benchmark…", "Saving benchmark session…"), Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            LynxBenchmarkService.start(
                                                context = context,
                                                mode = selectedMode,
                                                durationSeconds = if (selectedMode == "free") 0 else selectedDuration,
                                                targetPkg = targetApp?.packageName.orEmpty(),
                                                targetName = targetApp?.label.orEmpty()
                                            )
                                            Toast.makeText(
                                                context,
                                                L("Rekaman dimulai — buka aplikasi target Anda", "Recording started — open your target app"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    enabled = !isStopping,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (running) cs.error else cs.primary,
                                        contentColor = if (running) cs.onError else cs.onPrimary
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                ) {
                                    if (isStopping) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onError, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text(L("Menyimpan…", "Saving…"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    } else {
                                        Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text(
                                            text = when {
                                                running -> L("Hentikan & simpan", "Stop & save")
                                                selectedMode == "free" -> L("Mulai rekam", "Start recording")
                                                else -> L("Mulai uji", "Start test")
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                FilledTonalButton(
                                    onClick = {
                                        onOpenOverlay()
                                        runCatching {
                                            val i = Intent(context, LynxFloatingHudService::class.java)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
                                            else context.startService(i)
                                        }
                                    },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = settingsControlTrackColor(),
                                        contentColor = cs.onSurface
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Rounded.PictureInPictureAlt, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.size(5.dp))
                                    Text(L("Layar apung", "Overlay"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            // Monitored scope chips (compact, calm)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                listOf("Frame", L("Crash", "Crash"), L("Proses", "Process"), "Kernel", "Shader").forEach { tag ->
                                    BenchPill(tag, cs.onSurfaceVariant, settingsControlTrackColor())
                                }
                            }
                        }
                    }
                }

                // Latest result card
                if (latestSession != null) {
                    item(key = "last_result") {
                        val (vTone, vText) = BenchmarkSessionManager.verdictFor(
                            latestSession.jankyFramesPercent,
                            max(latestSession.peakTempC, latestSession.avgBatteryTempC),
                            en,
                            sampledFrames = latestSession.sampledFrames
                        )
                        val vFg = when (vTone) {
                            "ok" -> sem.safe
                            "warn" -> sem.warn
                            "neutral" -> cs.onSurfaceVariant
                            else -> cs.primary
                        }
                        SettingsGroupLabel(
                            text = L("Hasil terakhir", "Last result") + " · ${latestSession.sampledFrames} frame"
                        )
                        SettingsGroupCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = vFg.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(vFg))
                                        Text(vText, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BenchMetricTile(
                                        label = L("FPS rata-rata", "Average FPS"),
                                        value = String.format(Locale.US, "%.1f FPS", latestSession.averageFps),
                                        sub = String.format(Locale.US, "Median %.1f ms", latestSession.medianFrametimeMs),
                                        valueColor = sem.safe,
                                        onClick = { activeSheet = BenchSheet.Metric("fps") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    BenchMetricTile(
                                        label = L("1% terendah", "1% low"),
                                        value = String.format(Locale.US, "%.1f FPS", latestSession.fps1PercentLow),
                                        sub = L("Momen paling lambat", "Slowest dips"),
                                        valueColor = cs.onSurface,
                                        onClick = { activeSheet = BenchSheet.Metric("low1") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val jColor = when {
                                        latestSession.jankyFramesPercent <= 5f -> sem.safe
                                        latestSession.jankyFramesPercent > 12f -> sem.warn
                                        else -> cs.onSurface
                                    }
                                    val pTemp = max(latestSession.peakTempC, latestSession.avgBatteryTempC)
                                    BenchMetricTile(
                                        label = L("Frame tersendat", "Jank / stutter"),
                                        value = String.format(Locale.US, "%.1f%%", latestSession.jankyFramesPercent),
                                        sub = "${latestSession.jankyFramesCount} frame",
                                        valueColor = jColor,
                                        onClick = { activeSheet = BenchSheet.Metric("jank") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    BenchMetricTile(
                                        label = L("Suhu puncak", "Peak temp"),
                                        value = if (pTemp > 0f) String.format(Locale.US, "%.1f°C", pTemp) else "—",
                                        sub = when {
                                            pTemp <= 0f -> L("Tidak tersedia", "Unavailable")
                                            pTemp >= 43f -> L("Panas", "Hot")
                                            pTemp >= 39f -> L("Hangat", "Warm")
                                            else -> L("Sejuk", "Cool")
                                        },
                                        valueColor = if (pTemp >= 43f) sem.warn else cs.onSurface,
                                        onClick = { activeSheet = BenchSheet.Metric("temp") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (latestSession.frametimes.size >= 2) {
                                    FrametimeMiniChart(
                                        samples = latestSession.frametimes,
                                        safeColor = sem.safe,
                                        warnColor = sem.warn,
                                        lineColor = cs.primary
                                    )
                                }

                                Surface(
                                    onClick = { techExpanded = !techExpanded },
                                    shape = RoundedCornerShape(12.dp),
                                    color = settingsControlTrackColor(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            L("Detail teknis", "Technical details"),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Icon(if (techExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = cs.onSurfaceVariant)
                                    }
                                }
                                AnimatedVisibility(visible = techExpanded) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(shape = RoundedCornerShape(12.dp), color = settingsControlTrackColor()) {
                                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                                BenchKvRow(L("0.1% terendah", "0.1% low"), String.format(Locale.US, "%.1f FPS", latestSession.fps01PercentLow))
                                                SettingsInsetDivider(fullWidth = true)
                                                BenchKvRow(L("Variasi (jitter)", "Jitter"), String.format(Locale.US, "±%.1f ms", latestSession.frametimeJitterMs))
                                                SettingsInsetDivider(fullWidth = true)
                                                BenchKvRow(L("Persentil (50 / 95 / 99%)", "Percentiles (50 / 95 / 99%)"), String.format(Locale.US, "%.1f / %.1f / %.1f ms", latestSession.p50Ms, latestSession.p95Ms, latestSession.p99Ms))
                                                SettingsInsetDivider(fullWidth = true)
                                                val cpuStr = if (latestSession.avgCpuClockMhz > 0) "${latestSession.avgCpuClockMhz} MHz" else "—"
                                                val gpuStr = if (latestSession.avgGpuClockMhz > 0) "${latestSession.avgGpuClockMhz} MHz (${latestSession.avgGpuLoadPct}%)" else "—"
                                                BenchKvRow("CPU / GPU", "$cpuStr / $gpuStr")
                                                SettingsInsetDivider(fullWidth = true)
                                                val procStr = if (latestSession.pidStart > 0) {
                                                    val mem = if (latestSession.rssStartMb >= 0f && latestSession.rssEndMb >= 0f) {
                                                        String.format(Locale.US, " · %.0f→%.0f MB", latestSession.rssStartMb, latestSession.rssEndMb)
                                                    } else ""
                                                    "${L("Proses", "Process")} ${latestSession.pidStart}$mem"
                                                } else L("Tidak tersedia", "Unavailable")
                                                BenchKvRow(L("Proses & memori", "Process & memory"), procStr)
                                                SettingsInsetDivider(fullWidth = true)
                                                val shStr = if (latestSession.shaderAvailable && latestSession.shaderStartMb >= 0f && latestSession.shaderEndMb >= 0f) {
                                                    String.format(Locale.US, "%.1f→%.1f MB (%+d)", latestSession.shaderStartMb, latestSession.shaderEndMb, latestSession.shaderDeltaFiles)
                                                } else L("Tidak tersedia", "Unavailable")
                                                BenchKvRow(L("Cache shader", "Shader cache"), shStr)
                                                SettingsInsetDivider(fullWidth = true)
                                                val crit = latestSession.crashCount + latestSession.anrCount
                                                BenchKvRow(
                                                    L("Crash / macet / kernel", "Crashes / freezes / kernel"),
                                                    "${latestSession.crashCount} / ${latestSession.anrCount} / ${latestSession.dmesgCount}",
                                                    valueColor = if (crit > 0) cs.error else sem.safe
                                                )
                                            }
                                        }
                                        FilledTonalButton(
                                            onClick = { activeSheet = BenchSheet.Events(latestSession.events, "${latestSession.appName} · ${latestSession.dateFormatted}") },
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = settingsControlTrackColor(),
                                                contentColor = cs.onSurface
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 42.dp)
                                        ) {
                                            Icon(Icons.Rounded.History, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.size(6.dp))
                                            Text(L("Lihat garis waktu event (${latestSession.events.size})", "View event timeline (${latestSession.events.size})"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Frame drop causes card
                    item(key = "drop_causes") {
                        SettingsGroupLabel(L("Penyebab frame drop", "Frame drop causes"))
                        SettingsGroupCard {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (latestSession.dropEvents.isEmpty()) {
                                    Surface(shape = RoundedCornerShape(12.dp), color = sem.safe.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(sem.safe))
                                            Text(L("Tidak ada stutter berarti selama pengujian.", "No significant stutter detected."), color = cs.onSurface, fontSize = 12.sp)
                                        }
                                    }
                                } else {
                                    if (latestSession.recommendation.isNotBlank()) {
                                        Surface(shape = RoundedCornerShape(12.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                                            Row(modifier = Modifier.padding(11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Rounded.Info, null, tint = cs.primary, modifier = Modifier.size(16.dp))
                                                Text(latestSession.recommendation, color = cs.onSurfaceVariant, fontSize = 11.8.sp, lineHeight = 16.sp)
                                            }
                                        }
                                    }
                                    latestSession.dropEvents.take(6).forEach { d ->
                                        Surface(shape = RoundedCornerShape(12.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Text(L("Detik ke-${d.offsetSec}", "At ${d.offsetSec}s"), color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                        val isAlert = d.source.equals("dmesg", true) || d.source.equals("Kernel", true) || d.source.equals("Crash", true)
                                                        BenchPill(
                                                            BenchmarkSessionManager.localizeEventSource(d.source, en),
                                                            if (isAlert) sem.warn else cs.onSurfaceVariant,
                                                            if (isAlert) sem.warn.copy(alpha = 0.16f) else cs.surface
                                                        )
                                                    }
                                                    Text(String.format(Locale.US, "%.1f ms", d.frameTimeMs), color = sem.warn, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                                }
                                                Text(d.cause, color = cs.onSurfaceVariant, fontSize = 11.6.sp)
                                                if (d.gpuClockMhz > 0 || d.tempC > 0f) {
                                                    Text("${d.gpuClockMhz} MHz · ${d.gpuLoadPct}% · ${String.format(Locale.US, "%.1f°C", d.tempC)}", color = cs.onSurfaceVariant.copy(alpha = 0.72f), fontFamily = FontFamily.Monospace, fontSize = 10.4.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Tab 1: Pure unified Riwayat pengujian + Jump card to Pemeliharaan sistem
                item(key = "hist_hdr") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (sessionsLoaded) {
                                L("Riwayat pengujian (${unifiedSessions.size})", "Saved tests (${unifiedSessions.size})")
                            } else {
                                L("Riwayat pengujian", "Saved tests")
                            },
                            color = cs.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (sessionsLoaded && savedSessions.isNotEmpty()) {
                            TextButton(onClick = { activeSheet = BenchSheet.ConfirmClearAll }) {
                                Icon(Icons.Rounded.DeleteOutline, null, tint = cs.error, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(L("Bersihkan", "Clear all"), color = cs.error, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (!sessionsLoaded) {
                    item(key = "hist_loading") {
                        LynxSkeletonList(rowCount = 3, showIcon = false)
                        Spacer(Modifier.height(8.dp))
                    }
                } else if (unifiedSessions.isEmpty()) {
                    item(key = "hist_empty") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) cs.surfaceContainerLow else cs.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(L("Belum ada rekaman tersimpan", "No saved tests yet"), color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(L("Mulai uji di tab Uji frame untuk menyimpan hasil pertama.", "Start a test in the Frame test tab to save your first result."), color = cs.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    items(items = unifiedSessions, key = { it.id }) { s ->
                        val idx = unifiedSessions.indexOf(s)
                        val prev = unifiedSessions.getOrNull(idx + 1)
                        val delta = BenchmarkSessionManager.sessionDeltaBadge(s, prev, en)
                        val crashTotal = s.crashCount + s.anrCount
                        val hasCrash = crashTotal > 0

                        SettingsGroupCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeSheet = BenchSheet.SessionDetail(s) }
                                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        BenchPill("#${s.sessionNumber}", cs.onSurfaceVariant, settingsControlTrackColor())
                                        BenchPill(if (s.mode == "free") L("Bebas", "Free") else L("Terjadwal", "Timed"), cs.onSurfaceVariant, settingsControlTrackColor())
                                        if (hasCrash) {
                                            BenchPill(
                                                if (en) "$crashTotal ${if (crashTotal == 1) "crash" else "crashes"}" else "$crashTotal crash",
                                                cs.onErrorContainer,
                                                cs.errorContainer
                                            )
                                        }
                                        if (delta != null) {
                                            BenchPill(
                                                delta.first,
                                                if (delta.second) sem.safe else sem.warn,
                                                (if (delta.second) sem.safe else sem.warn).copy(alpha = 0.14f)
                                            )
                                        }
                                    }
                                    IconButton(onClick = { activeSheet = BenchSheet.SessionReport(s) }, modifier = Modifier.size(44.dp)) {
                                        Icon(Icons.Rounded.Share, L("Bagikan", "Share"), tint = cs.primary, modifier = Modifier.size(18.dp))
                                    }
                                    if (!s.id.startsWith("legacy_")) {
                                        IconButton(onClick = { activeSheet = BenchSheet.ConfirmDelete(s) }, modifier = Modifier.size(44.dp)) {
                                            Icon(Icons.Rounded.DeleteOutline, L("Hapus", "Delete"), tint = cs.error, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                Row(modifier = Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    BenchPill(String.format(Locale.US, "%.1f FPS", s.averageFps), cs.primary, settingsControlTrackColor(), mono = true)
                                    BenchPill(String.format(Locale.US, "1%% %.1f", s.fps1PercentLow), cs.onSurface, settingsControlTrackColor(), mono = true)
                                    BenchPill(
                                        if (en) String.format(Locale.US, "%.1f%% jank", s.jankyFramesPercent)
                                        else String.format(Locale.US, "%.1f%% sendat", s.jankyFramesPercent),
                                        if (s.jankyFramesPercent <= 5f) sem.safe else if (s.jankyFramesPercent > 12f) sem.warn else cs.onSurface,
                                        settingsControlTrackColor(),
                                        mono = true
                                    )
                                    BenchPill(
                                        if (en) "${s.durationSeconds}s" else "${s.durationSeconds} dtk",
                                        cs.onSurfaceVariant,
                                        settingsControlTrackColor(),
                                        mono = true
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${s.appName.ifBlank { s.appPackage }} · ${s.dateFormatted}",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.4.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(L("Detail ›", "Detail ›"), color = cs.primary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }

                item(key = "jump_maint") {
                    Spacer(Modifier.height(4.dp))
                    SettingsGroupCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 58.dp)
                                .clickable { onNavigateToMaintenance() }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Build, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Column(Modifier.weight(1f)) {
                                Text(L("Pemeliharaan sistem", "System maintenance"), color = cs.onSurface, fontSize = 13.4.sp, fontWeight = FontWeight.Medium)
                                Text(L("Pembersihan cache, penyimpanan & audio perangkat", "Cache cleanup, storage care & device audio"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(36.dp).navigationBarsPadding())
            }
        }
        }
    }

    // Full-screen overlays for dense / scrolling views (matches HTML preview & avoids pager swipe conflict)
    when (val sheet = activeSheet) {
        BenchSheet.AppPicker -> {
            val q = appQuery.trim()
            val ql = q.lowercase(Locale.ROOT)
            val looksLikePkg = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$""").matches(q)
            val filtered = installedApps.filter {
                (appFilter != "game" || it.isGame) &&
                    (ql.isEmpty() || it.label.lowercase(Locale.ROOT).contains(ql) || it.packageName.lowercase(Locale.ROOT).contains(ql))
            }
            LaunchedEffect(filtered.size) {
                AppIconLoader.preload(context, filtered.take(40).map { it.packageName })
            }
            LynxFullScreenOverlay(
                title = L("Pilih aplikasi target", "Select target app"),
                subtitle = L("Aplikasi terpasang di perangkat", "Installed apps on device"),
                onDismiss = { activeSheet = null },
                scrollableBody = false
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val focusManager = LocalFocusManager.current
                    OutlinedTextField(
                        value = appQuery,
                        onValueChange = { appQuery = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (appQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { appQuery = "" },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = L("Bersihkan", "Clear"),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        placeholder = { Text(L("Cari nama atau ketik paket...", "Search name or type package..."), fontSize = 13.sp) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(shape = RoundedCornerShape(10.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            BenchMiniSeg(L("Semua", "All"), appFilter == "all", true, { appFilter = "all" }, Modifier.weight(1f))
                            BenchMiniSeg(L("Game", "Games"), appFilter == "game", true, { appFilter = "game" }, Modifier.weight(1f))
                        }
                    }
                    LynxPullToRefreshBox(
                        isRefreshing = isRefreshingApps,
                        onRefresh = { refreshAppPicker() },
                        enabled = !liveState.isRunning && !isStopping && !isExportingZip && !isLoadingApps,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                        item(key = "auto_detect") {
                            AppPickerRow(
                                title = L("Deteksi otomatis", "Auto-detect"),
                                subtitle = L("Pakai aplikasi yang aktif saat mulai uji", "Uses the active app on start"),
                                glyph = "A",
                                packageName = null,
                                selected = targetApp == null,
                                onClick = { targetApp = null; appQuery = ""; activeSheet = null }
                            )
                        }
                        if (looksLikePkg) {
                            item(key = "custom_pkg") {
                                AppPickerRow(
                                    title = L("Gunakan paket ini", "Use this package"),
                                    subtitle = q,
                                    glyph = "+",
                                    packageName = q,
                                    selected = false,
                                    onClick = {
                                        targetApp = AppInfo(q, q.substringAfterLast('.'), false)
                                        appQuery = ""
                                        activeSheet = null
                                    }
                                )
                            }
                        }
                        if (isLoadingApps) {
                            item(key = "loading_apps") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    LynxProgressCard(
                                        title = L("Memuat daftar aplikasi…", "Loading installed apps…"),
                                        subtitle = L("Membaca nama dan ikon aplikasi dari perangkat", "Reading app names and icons from device")
                                    )
                                    LynxSkeletonList(rowCount = 5, showIcon = true)
                                }
                            }
                        } else if (appsLoadFailed || filtered.isEmpty()) {
                            item(key = "empty_or_retry_apps") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = settingsSheetCardColor(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                appsLoadFailed -> L("Gagal memuat daftar aplikasi", "Couldn't load installed apps")
                                                installedApps.isEmpty() -> L("Tidak ada aplikasi terpasang terdeteksi", "No installed apps detected")
                                                appFilter == "game" -> L("Tidak ada game yang cocok", "No matching games found")
                                                else -> L("Tidak ada aplikasi yang cocok", "No matching apps found")
                                            },
                                            color = cs.onSurface,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = when {
                                                appsLoadFailed || installedApps.isEmpty() -> L("Coba muat ulang daftar atau ketik nama paket di atas.", "Try reloading the list or type a package name above.")
                                                else -> L("Ubah kata kunci pencarian atau pilih filter Semua.", "Try a different search or switch to All.")
                                            },
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.8.sp
                                        )
                                        if (appsLoadFailed || installedApps.isEmpty()) {
                                            FilledTonalButton(
                                                onClick = { appsLoaded = false; appsLoadFailed = false; appsRetryKey++ },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(L("Coba lagi", "Retry"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        } else if (appQuery.isNotEmpty() || appFilter != "all") {
                                            FilledTonalButton(
                                                onClick = { appQuery = ""; appFilter = "all" },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(L("Reset filter", "Reset filters"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(filtered, key = { it.packageName }) { app ->
                                AppPickerRow(
                                    title = app.label.ifBlank { app.packageName },
                                    subtitle = app.packageName + if (app.isGame) " · Game" else "",
                                    glyph = (app.label.ifBlank { app.packageName }).firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                    packageName = app.packageName,
                                    selected = targetApp?.packageName == app.packageName,
                                    onClick = { targetApp = app; appQuery = ""; activeSheet = null }
                                )
                            }
                        }
                    }
                    }
                }
            }
        }

        is BenchSheet.Events -> {
            LynxFullScreenOverlay(
                title = L("Garis waktu event sesi", "Session event timeline"),
                subtitle = sheet.subtitle,
                onDismiss = { activeSheet = null },
                scrollableBody = true,
                bottomBar = {
                    FilledTonalButton(
                        onClick = { activeSheet = null },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(L("Tutup", "Close")) }
                }
            ) {
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (sheet.list.isEmpty()) {
                            Text(L("Tidak ada event penting tercatat.", "No notable events recorded."), color = cs.onSurfaceVariant, fontSize = 12.2.sp)
                        } else {
                            sheet.list.forEach { ev ->
                                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        BenchmarkSessionManager.formatDuration(ev.elapsedSec),
                                        color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.6.sp,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                    val fg = when (ev.severity) {
                                        "warn" -> sem.warn
                                        "err" -> cs.error
                                        "ok" -> sem.safe
                                        else -> cs.onSurfaceVariant
                                    }
                                    BenchPill(BenchmarkSessionManager.localizeEventSource(ev.source, en), fg, fg.copy(alpha = 0.14f))
                                    Text(ev.message, color = cs.onSurface, fontSize = 11.8.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        is BenchSheet.SessionDetail -> {
            val s = sheet.session
            val (tone, verdict) = BenchmarkSessionManager.verdictFor(
                s.jankyFramesPercent,
                max(s.peakTempC, s.avgBatteryTempC),
                en,
                sampledFrames = s.sampledFrames
            )
            val vFg = when (tone) { "ok" -> sem.safe; "warn" -> sem.warn; "neutral" -> cs.onSurfaceVariant; else -> cs.primary }
            LynxFullScreenOverlay(
                title = L("Detail sesi #${s.sessionNumber}", "Session #${s.sessionNumber} detail"),
                subtitle = "${s.appName.ifBlank { s.appPackage }} · ${s.dateFormatted}",
                onDismiss = { activeSheet = null },
                scrollableBody = true,
                bottomBar = {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { activeSheet = null }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp), shape = RoundedCornerShape(14.dp)) {
                            Text(L("Tutup", "Close"))
                        }
                        Button(onClick = { activeSheet = BenchSheet.SessionReport(s) }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(5.dp))
                            Text(L("Bagikan", "Share"))
                        }
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(12.dp), color = vFg.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                        Text(verdict, color = cs.onSurface, fontSize = 12.2.sp, modifier = Modifier.padding(11.dp))
                    }
                    if (s.frametimes.size >= 2) {
                        FrametimeMiniChart(s.frametimes, sem.safe, sem.warn, cs.primary)
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            BenchKvRow(L("FPS / 1% / 0.1%", "FPS / 1% / 0.1%"), String.format(Locale.US, "%.1f / %.1f / %.1f", s.averageFps, s.fps1PercentLow, s.fps01PercentLow))
                            SettingsInsetDivider(fullWidth = true)
                            BenchKvRow(L("Persentil (50 / 95 / 99%)", "Percentiles (50 / 95 / 99%)"), String.format(Locale.US, "%.1f / %.1f / %.1f ms", s.p50Ms, s.p95Ms, s.p99Ms))
                            SettingsInsetDivider(fullWidth = true)
                            val detailProc = if (s.pidStart > 0) {
                                val mem = if (s.rssEndMb >= 0f) String.format(Locale.US, " · %.0f MB", s.rssEndMb) else ""
                                "${L("Proses", "Process")} ${s.pidStart}$mem"
                            } else "—"
                            BenchKvRow(L("Proses & memori", "Process & memory"), detailProc)
                            SettingsInsetDivider(fullWidth = true)
                            BenchKvRow(L("Cache shader", "Shader cache"), if (s.shaderAvailable && s.shaderStartMb >= 0f && s.shaderEndMb >= 0f) String.format(Locale.US, "%.1f→%.1f MB (%+d)", s.shaderStartMb, s.shaderEndMb, s.shaderDeltaFiles) else "—")
                            SettingsInsetDivider(fullWidth = true)
                            BenchKvRow(L("Crash / macet / memori / kernel", "Crashes / freezes / memory / kernel"), "${s.crashCount} / ${s.anrCount} / ${s.lmkCount} / ${s.dmesgCount}")
                        }
                    }
                }
            }
        }

        is BenchSheet.SessionReport -> {
            val s = sheet.session
            val reportText = remember(s, en) { BenchmarkSessionManager.buildReportText(s, en) }
            LynxFullScreenOverlay(
                title = L("Laporan lengkap sesi", "Full session report"),
                subtitle = L("Sesi #${s.sessionNumber} · ${s.appName.ifBlank { s.appPackage }}", "Session #${s.sessionNumber} · ${s.appName.ifBlank { s.appPackage }}"),
                onDismiss = { if (!isExportingZip) activeSheet = null },
                scrollableBody = true,
                bottomBar = {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                if (!isExportingZip) {
                                    isExportingZip = true
                                    scope.launch {
                                        val res = BenchmarkSessionManager.exportSessionZip(context, s)
                                        isExportingZip = false
                                        if (res != null) {
                                            Toast.makeText(context, L("Tersimpan di ${res.displayLocation} (${res.entryCount} berkas)", "Saved to ${res.displayLocation} (${res.entryCount} files)"), Toast.LENGTH_LONG).show()
                                            BenchmarkSessionManager.shareZipFile(context, res.cacheFile)
                                            activeSheet = null
                                        } else {
                                            Toast.makeText(context, L("Gagal mengekspor arsip .zip", "Failed to export .zip archive"), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            enabled = !isExportingZip,
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = settingsControlTrackColor(), contentColor = cs.onSurface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                        ) {
                            if (isExportingZip) {
                                CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onSurface, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(L("Menyiapkan…", "Packing…"), fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(5.dp))
                                Text(L("Ekspor .zip", "Export .zip"), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = {
                                BenchmarkSessionManager.exportSavedSessionReport(context, s)
                                activeSheet = null
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(5.dp))
                            Text(L("Salin teks", "Copy text"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = reportText,
                            color = cs.onSurface,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.8.sp,
                            lineHeight = 15.5.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Text(
                        L("Arsip lengkap (.zip) berisi 10 berkas akan disimpan ke /sdcard/Lynx/reports/.", "The complete 10-file archive (.zip) will be saved to /sdcard/Lynx/reports/."),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.4.sp
                    )
                }
            }
        }

        is BenchSheet.ConfirmDelete -> {
            val s = sheet.session
            LynxConfirmDialog(
                title = L("Hapus sesi #${s.sessionNumber}?", "Delete session #${s.sessionNumber}?"),
                message = L(
                    "Catatan sesi #${s.sessionNumber} (${s.appName.ifBlank { s.appPackage }} · ${s.dateFormatted}) akan dihapus permanen.",
                    "Session #${s.sessionNumber} (${s.appName.ifBlank { s.appPackage }} · ${s.dateFormatted}) will be permanently deleted."
                ),
                confirmLabel = L("Hapus", "Delete"),
                dismissLabel = L("Batal", "Cancel"),
                isDestructive = true,
                icon = Icons.Rounded.DeleteOutline,
                onConfirm = {
                    BenchmarkSessionManager.deleteSession(context, s.id)
                    activeSheet = null
                },
                onDismiss = { activeSheet = null }
            )
        }

        BenchSheet.ConfirmClearAll -> {
            val legacyCount = uiState.savedLabSessions.size
            val title = if (legacyCount > 0) {
                L("Bersihkan ${savedSessions.size} sesi baru?", "Clear ${savedSessions.size} saved sessions?")
            } else {
                L("Bersihkan semua riwayat?", "Clear all history?")
            }
            val msg = if (legacyCount > 0) {
                L(
                    "${savedSessions.size} catatan pengujian frame baru beserta lognya akan dihapus permanen. $legacyCount catatan lama tetap tersimpan.",
                    "${savedSessions.size} saved frame sessions and their logs will be permanently deleted. $legacyCount older legacy records will remain."
                )
            } else {
                L(
                    "Semua ${savedSessions.size} catatan pengujian frame beserta lognya akan dihapus permanen.",
                    "All ${savedSessions.size} saved frame sessions and logs will be permanently deleted."
                )
            }
            LynxConfirmDialog(
                title = title,
                message = msg,
                confirmLabel = L("Bersihkan", "Clear"),
                dismissLabel = L("Batal", "Cancel"),
                isDestructive = true,
                icon = Icons.Rounded.DeleteOutline,
                onConfirm = {
                    BenchmarkSessionManager.clearAllSessions(context)
                    activeSheet = null
                },
                onDismiss = { activeSheet = null }
            )
        }

        else -> activeSheet?.let { sheet ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = sheetState,
            containerColor = if (isDark) cs.surfaceContainerLow else cs.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (sheet) {
                    BenchSheet.Guide -> {
                        Text(L("Panduan cepat", "Quick guide"), color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                GuideItem(
                                    L("1. Uji kelancaran satu game", "1. Test one game's smoothness"),
                                    L("Pilih aplikasi (atau biarkan Deteksi otomatis), tekan Mulai uji, lalu buka game sampai selesai.", "Pick an app (or leave Auto-detect), tap Start test, then play until finished.")
                                )
                                SettingsInsetDivider(fullWidth = true)
                                GuideItem(
                                    L("2. Kenapa FPS tinggi tapi terasa patah?", "2. Why high FPS still stutters?"),
                                    L("Buka Detail teknis & garis waktu kejadian untuk memeriksa kompilasi shader, jeda pembersihan memori, suhu, atau crash.", "Open Technical details & Event timeline to spot shader compiles, memory cleanup pauses, thermal limits, or crashes.")
                                )
                                SettingsInsetDivider(fullWidth = true)
                                GuideItem(
                                    L("3. Perawatan & pembersihan perangkat", "3. Device cleanup & maintenance"),
                                    L("Buka Alat → Pemeliharaan sistem untuk membersihkan cache dan merapikan penyimpanan.", "Open Tools → System maintenance for cache cleanup and storage care.")
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { activeSheet = null },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(L("Mengerti", "Got it")) }
                    }

                    BenchSheet.AppPicker, is BenchSheet.Events, is BenchSheet.SessionDetail, is BenchSheet.SessionReport, is BenchSheet.ConfirmDelete, BenchSheet.ConfirmClearAll -> Unit

                    is BenchSheet.Metric -> {
                        val (title, meaning, comfort, check) = when (sheet.key) {
                            "fps" -> listOf(
                                L("FPS rata-rata", "Average FPS"),
                                L("Jumlah gambar per detik selama pengujian. Makin tinggi makin halus.", "Frames drawn per second during the test. Higher means smoother motion."),
                                L("55–60 FPS (60Hz) · 85–120 FPS (90/120Hz).", "55–60 FPS (60Hz) · 85–120 FPS (90/120Hz)."),
                                L("Jika FPS tinggi tapi terasa patah, cek 1% terendah.", "If FPS is high yet feels choppy, inspect 1% low.")
                            )
                            "low1" -> listOf(
                                L("1% terendah", "1% low FPS"),
                                L("Rata-rata 1% momen paling lambat — paling terasa saat game tiba-tiba tersendat.", "Average of the slowest 1% moments — best reflects sudden hitches."),
                                L("Selisih ideal terhadap FPS rata-rata ≤ 12–15 FPS.", "Ideal gap vs average FPS is ≤ 12–15 FPS."),
                                L("Selisih besar menandakan kompilasi shader, pemuatan aset, atau pembatasan suhu.", "A large gap hints at shader compiles, loading, or thermal limits.")
                            )
                            "jank" -> listOf(
                                L("Frame tersendat (jank)", "Stutter / jank"),
                                L("Persentase frame yang terlambat tampil dibanding target layar.", "Percentage of frames delivered late vs display pacing."),
                                L("≤ 5% Mulus · 5–12% Wajar · > 12% Terasa patah.", "≤ 5% Smooth · 5–12% Noticeable · > 12% Choppy."),
                                L("Cek kartu Penyebab frame drop untuk sumber masalahnya.", "Inspect Frame drop causes to pinpoint the source.")
                            )
                            else -> listOf(
                                L("Suhu puncak (°C)", "Peak temp (°C)"),
                                L("Suhu baterai tertinggi yang tercatat selama pengujian.", "Highest battery temperature reached during the test."),
                                L("< 39°C Sejuk · 39–42°C Hangat wajar · 43°C+ Panas.", "< 39°C Cool · 39–42°C Warm · 43°C+ Hot."),
                                L("Di atas 43°C sistem biasanya mulai menurunkan clock.", "Above 43°C, devices usually throttle clocks.")
                            )
                        }
                        Text(title, color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                DictBlock(L("Apa artinya?", "What is this?"), cs.primary, meaning)
                                SettingsInsetDivider(fullWidth = true)
                                DictBlock(L("Patokan nyaman", "Comfort range"), sem.safe, comfort)
                                SettingsInsetDivider(fullWidth = true)
                                DictBlock(L("Kapan perlu dicek?", "When to check?"), sem.warn, check)
                            }
                        }
                        FilledTonalButton(onClick = { activeSheet = null }, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp), shape = RoundedCornerShape(14.dp)) {
                            Text(L("Mengerti", "Got it"))
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun BenchSegTab(label: String, badge: String?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) cs.primaryContainer else Color.Transparent,
        modifier = modifier.defaultMinSize(minHeight = 42.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(label, color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 12.6.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            if (!badge.isNullOrBlank()) {
                Spacer(Modifier.size(5.dp))
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (selected) cs.primary.copy(alpha = 0.2f) else settingsControlTrackColor()).padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(badge, color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun BenchMiniSeg(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = { if (enabled) onClick() },
        shape = RoundedCornerShape(8.dp),
        color = if (selected) cs.primaryContainer else Color.Transparent,
        modifier = modifier.defaultMinSize(minHeight = 34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                color = (if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant).copy(alpha = if (enabled) 1f else 0.45f),
                fontSize = 11.4.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun BenchPill(text: String, fg: Color, bg: Color, mono: Boolean = false) {
    Box(modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(
            text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1
        )
    }
}

@Composable
private fun BenchMetricTile(
    label: String,
    value: String,
    sub: String,
    valueColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = settingsControlTrackColor(),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = cs.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.Info, null, tint = cs.onSurfaceVariant.copy(alpha = 0.55f), modifier = Modifier.size(13.dp))
            }
            Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
            Text(sub, color = cs.onSurfaceVariant.copy(alpha = 0.78f), fontSize = 10.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BenchKvRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    val cs = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 11.8.sp, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontSize = 11.8.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FrametimeMiniChart(samples: List<Float>, safeColor: Color, warnColor: Color, lineColor: Color) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor(), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Canvas(modifier = Modifier.fillMaxWidth().height(64.dp)) {
                val maxV = max(42f, samples.maxOrNull() ?: 42f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                val y16 = size.height * (1f - (16.6f / maxV).coerceIn(0f, 1f))
                val y33 = size.height * (1f - (33.3f / maxV).coerceIn(0f, 1f))
                drawLine(safeColor.copy(alpha = 0.55f), Offset(0f, y16), Offset(size.width, y16), strokeWidth = 1.5f, pathEffect = dash)
                drawLine(warnColor.copy(alpha = 0.6f), Offset(0f, y33), Offset(size.width, y33), strokeWidth = 1.5f, pathEffect = dash)
                val path = Path()
                samples.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (samples.size - 1).coerceAtLeast(1)) * size.width
                    val y = size.height * (1f - (v / maxV).coerceIn(0f, 1f))
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, lineColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(safeColor)
                    )
                    Text("16.6 ms (60 FPS)", color = safeColor, fontSize = 9.8.sp, fontFamily = FontFamily.Monospace)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(warnColor)
                    )
                    Text("33.3 ms (30 FPS)", color = warnColor, fontSize = 9.8.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun AppPickerRow(
    title: String,
    subtitle: String,
    glyph: String,
    packageName: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.border(1.dp, cs.primary, RoundedCornerShape(12.dp)) else Modifier)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!packageName.isNullOrBlank()) {
                AppIconImage(
                    packageName = packageName,
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp))
                )
            } else {
                Box(
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(cs.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(glyph, color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = cs.onSurface, fontSize = 13.2.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = cs.onSurfaceVariant, fontSize = 10.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (selected) BenchPill(if (AppLocale.isEnglish(LocalContext.current)) "Active" else "Aktif", cs.onPrimaryContainer, cs.primaryContainer)
        }
    }
}

@Composable
private fun GuideItem(title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = cs.onSurfaceVariant, fontSize = 11.8.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun DictBlock(title: String, accent: Color, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(body, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.4.sp, lineHeight = 17.sp)
    }
}
