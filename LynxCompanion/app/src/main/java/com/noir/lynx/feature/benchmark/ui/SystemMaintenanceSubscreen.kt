package com.noir.lynx.feature.benchmark.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.BenchmarkResourceSummary
import com.noir.lynx.data.LynxBenchmarkRepository
import com.noir.lynx.data.LynxKernelDiagnosticsRepository
import com.noir.lynx.designsystem.controls.LynxCompactSearchBar
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxLivePulseDot
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSmoothProgressBar
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.AppCacheDetail
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.ArtCompileProgress
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.ArtPackageEntry
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.ArtScanProgress
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.ArtScanResult
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempAppCacheEntry
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempCleanProgress
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempFileGroup
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempOtherFileEntry
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempScanProgress
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempScanResult
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.refreshKernelSummary
import com.noir.lynx.ui.refreshState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private data class MaintConfirm(
    val action: String,
    val title: String,
    val body: String,
    val confirmLabel: String,
    val isDestructive: Boolean,
    val hint: String? = null
)

private sealed interface MaintOverlay {
    data object None : MaintOverlay
    data object TempCleaner : MaintOverlay
    data class AppCacheDetailView(val entry: TempAppCacheEntry) : MaintOverlay
    data class FilePreviewView(val entry: TempOtherFileEntry) : MaintOverlay
    data object ArtManager : MaintOverlay
    data class ArtDetailView(val entry: ArtPackageEntry) : MaintOverlay
}

private data class SwapCapacityGb(val usedGb: Float = -1f, val totalGb: Float = -1f)

/**
 * SystemMaintenanceSubscreen v3 — Dedicated maintenance hub with live M3 progress animations,
 * localized user-friendly copy, Precision Temp Cleaner, and Per-App ART Compiler Manager.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemMaintenanceSubscreen(
    viewModel: LynxViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialOverlay: String? = null
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id

    var summary by remember { mutableStateOf(BenchmarkResourceSummary()) }
    var swapCap by remember { mutableStateOf(SwapCapacityGb()) }
    var isLoadingSummary by remember { mutableStateOf(true) }
    var isRefreshingAll by remember { mutableStateOf(false) }
    var isPullRefreshingMain by remember { mutableStateOf(false) }
    var isPullRefreshingTemp by remember { mutableStateOf(false) }
    var isPullRefreshingArt by remember { mutableStateOf(false) }

    val busyMap = remember { mutableStateMapOf<String, Boolean>() }
    var activeActionKey by remember { mutableStateOf<String?>(null) }
    var activeActionStatus by remember { mutableStateOf<String?>(null) }

    val lastRunMap = remember {
        mutableStateMapOf<String, String>().apply {
            putAll(SystemMaintenanceToolsRepository.getLastRunMap(context))
        }
    }
    var confirmSpec by remember { mutableStateOf<MaintConfirm?>(null) }
    var activeOverlay by remember { mutableStateOf<MaintOverlay>(MaintOverlay.None) }

    // Precision Temp Cleaner state
    var isScanningTemp by remember { mutableStateOf(false) }
    var tempScanProgress by remember { mutableStateOf<TempScanProgress?>(null) }
    var isCleaningTemp by remember { mutableStateOf(false) }
    var tempCleanProgress by remember { mutableStateOf<TempCleanProgress?>(null) }
    var tempScan by remember { mutableStateOf<TempScanResult?>(null) }
    var tempTab by remember { mutableIntStateOf(0) } // 0=apps, 1=files
    var tempQuery by remember { mutableStateOf("") }
    var tempMinMb by remember { mutableIntStateOf(1) }
    var tempAgeFilter by remember { mutableStateOf("all") } // all | 7 | 30

    // ART Compiler Manager state
    var isScanningArt by remember { mutableStateOf(false) }
    var artScanProgress by remember { mutableStateOf<ArtScanProgress?>(null) }
    var artScan by remember { mutableStateOf<ArtScanResult?>(null) }
    var artProfile by remember { mutableStateOf("speed-profile") }
    var artTab by remember { mutableStateOf("all") } // all | user | system | unopt
    var artQuery by remember { mutableStateOf("") }
    var isCompilingArt by remember { mutableStateOf(false) }
    var activeDetailAction by remember { mutableStateOf<String?>(null) } // "compile" | "reset"
    var artProgress by remember { mutableStateOf<ArtCompileProgress?>(null) }
    val artCancelFlag = remember { AtomicBoolean(false) }

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    val anyQuickActionBusy = busyMap.values.any { it }

    fun actionTitle(key: String): String = when (key) {
        "fstrim" -> L("Rapikan penyimpanan", "Trim storage")
        "clean_memory_and_cache" -> L("Rapikan memori", "Clean memory")
        "clean_shader_cache" -> L("Bersihkan cache shader", "Rebuild shader cache")
        "restart_audioserver" -> L("Mulai ulang audio", "Restart audio")
        "restart_media" -> L("Mulai ulang media", "Restart media")
        "flush_logs" -> L("Bersihkan log sistem", "Clear system logs")
        "reset_to_stock" -> L("Reset parameter kernel", "Reset kernel parameters")
        else -> L("Memproses…", "Working…")
    }

    fun refreshSummary(): Job = scope.launch {
        try {
            summary = LynxBenchmarkRepository.readResourceSummary()
            swapCap = readSwapCapacityGb()
        } finally {
            isLoadingSummary = false
        }
    }

    fun refreshTempScan(): Job? {
        if (isScanningTemp) return null
        isScanningTemp = true
        tempScanProgress = TempScanProgress(L("Menyiapkan pemindaian…", "Preparing scan…"), 0.05f)
        return scope.launch {
            try {
                tempScan = SystemMaintenanceToolsRepository.scanTempTargets(
                    context = context,
                    english = en,
                    onProgress = { p -> scope.launch { tempScanProgress = p } }
                )
            } finally {
                isScanningTemp = false
                tempScanProgress = null
            }
        }
    }

    fun refreshArtScan(): Job? {
        if (isScanningArt || isCompilingArt) return null
        isScanningArt = true
        artScanProgress = ArtScanProgress(L("Menyiapkan pemindaian…", "Preparing scan…"), 0.05f)
        return scope.launch {
            try {
                artScan = SystemMaintenanceToolsRepository.scanArtPackages(
                    context = context,
                    english = en,
                    onProgress = { p -> scope.launch { artScanProgress = p } }
                )
            } finally {
                isScanningArt = false
                artScanProgress = null
            }
        }
    }

    fun pullRefreshMain() {
        if (isPullRefreshingMain || isCleaningTemp || anyQuickActionBusy || isCompilingArt) return
        isPullRefreshingMain = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    refreshSummary().join()
                }
            } finally {
                isPullRefreshingMain = false
            }
        }
    }

    fun pullRefreshTemp() {
        if (isPullRefreshingTemp || isCleaningTemp || anyQuickActionBusy || isCompilingArt || isScanningTemp) return
        isPullRefreshingTemp = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    refreshTempScan()?.join()
                }
            } finally {
                isPullRefreshingTemp = false
            }
        }
    }

    fun pullRefreshArt() {
        if (isPullRefreshingArt || isCleaningTemp || anyQuickActionBusy || isCompilingArt || isScanningArt) return
        isPullRefreshingArt = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    refreshArtScan()?.join()
                }
            } finally {
                isPullRefreshingArt = false
            }
        }
    }

    fun refreshAllWithToast() {
        if (isRefreshingAll) return
        isRefreshingAll = true
        scope.launch {
            summary = LynxBenchmarkRepository.readResourceSummary()
            swapCap = readSwapCapacityGb()
            isLoadingSummary = false
            if (tempScan != null && !isScanningTemp && !isCleaningTemp) {
                isScanningTemp = true
                tempScanProgress = TempScanProgress(L("Menyiapkan pemindaian…", "Preparing scan…"), 0.05f)
                tempScan = SystemMaintenanceToolsRepository.scanTempTargets(
                    context = context,
                    english = en,
                    onProgress = { p -> scope.launch { tempScanProgress = p } }
                )
                isScanningTemp = false
                tempScanProgress = null
            }
            if (artScan != null && !isScanningArt && !isCompilingArt) {
                isScanningArt = true
                artScanProgress = ArtScanProgress(L("Menyiapkan pemindaian…", "Preparing scan…"), 0.05f)
                artScan = SystemMaintenanceToolsRepository.scanArtPackages(
                    context = context,
                    english = en,
                    onProgress = { p -> scope.launch { artScanProgress = p } }
                )
                isScanningArt = false
                artScanProgress = null
            }
            isRefreshingAll = false
            Toast.makeText(context, L("Kondisi perangkat diperbarui", "Device status refreshed"), Toast.LENGTH_SHORT).show()
        }
    }

    fun runAction(action: String) {
        if (busyMap[action] == true) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        busyMap[action] = true
        activeActionKey = action
        activeActionStatus = L("Menyiapkan…", "Preparing…")
        scope.launch {
            val (ok, msg) = if (action == "clean_shader_cache") {
                val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.topjohnwu.superuser.Shell.cmd(
                        "rm -rf /data/local/tmp/shader_cache/* 2>/dev/null",
                        "rm -rf /data/system/graphics_driver/* 2>/dev/null",
                        "find /data/data/ -name '*shader*' -type f -delete 2>/dev/null",
                        "find /data/user_de/0/ -name '*shader*' -type f -delete 2>/dev/null"
                    ).exec()
                }
                if (res.isSuccess) true to L("Cache shader GPU dibersihkan", "GPU shader cache cleared")
                else false to L("Sebagian cache shader gagal dibersihkan", "Failed to clear some shader caches")
            } else {
                LynxKernelDiagnosticsRepository.executeQuickMaintenance(
                    action = action,
                    english = en,
                    onStatus = { status -> scope.launch { if (activeActionKey == action) activeActionStatus = status } }
                )
            }
            busyMap[action] = false
            if (activeActionKey == action) {
                activeActionKey = null
                activeActionStatus = null
            }
            if (ok) {
                lastRunMap[action] = SystemMaintenanceToolsRepository.recordLastRun(context, action)
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            refreshSummary()
            if (action == "drop_caches" || action == "compact_memory" || action == "clean_memory_and_cache" || action == "reset_to_stock") {
                viewModel.refreshState()
                viewModel.refreshKernelSummary()
            }
        }
    }

    fun lastLabel(key: String): String =
        lastRunMap[key]?.let { " · ${L("Terakhir", "Last")} $it" } ?: ""

    LaunchedEffect(Unit) {
        refreshSummary()
    }

    LaunchedEffect(initialOverlay) {
        when (initialOverlay) {
            "temp_cleaner" -> {
                activeOverlay = MaintOverlay.TempCleaner
                if (tempScan == null && !isScanningTemp) refreshTempScan()
            }
            "art_manager" -> {
                activeOverlay = MaintOverlay.ArtManager
                if (artScan == null && !isScanningArt) refreshArtScan()
            }
        }
    }

    val cleanableMb = remember(tempScan) {
        val scan = tempScan ?: return@remember 0f
        val appBytes = scan.appCaches.filter { !it.isRunning && !it.isWhitelisted }.sumOf { it.cleanableBytes }
        val fileBytes = scan.otherFiles.filter { it.groupKey != TempFileGroup.SYSTEM_TEMP }.sumOf { it.sizeBytes }
        (appBytes + fileBytes) / (1024f * 1024f)
    }

    val unoptArtCount = remember(artScan) { artScan?.packages?.count { it.isUnoptimized } ?: 0 }
    val totalArtCount = artScan?.packages?.size ?: 0

    val refreshSpinTransition = rememberInfiniteTransition(label = "maint_refresh_spin")
    val refreshAngle by refreshSpinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "maint_refresh_angle"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Pemeliharaan sistem", "System maintenance"),
            subtitle = L("Penyimpanan, RAM & pemulihan", "Storage, RAM & recovery"),
            onBack = onBack,
            backContentDescription = L("Kembali ke Alat", "Back to Tools"),
            categoryIcon = Icons.Rounded.Build,
            categoryAccent = cs.primary,
            containerColor = if (isDark) cs.background else cs.surfaceContainerHigh,
            showDivider = isScrolled,
            actions = {
                IconButton(
                    onClick = { refreshAllWithToast() },
                    enabled = !isRefreshingAll,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = L("Segarkan", "Refresh"),
                        tint = if (isRefreshingAll) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(if (isRefreshingAll) refreshAngle else 0f)
                    )
                }
            }
        )
        LynxIndeterminateStrip(
            visible = isLoadingSummary || isRefreshingAll || anyQuickActionBusy || isScanningTemp || isCleaningTemp || isScanningArt || isCompilingArt
        )

        LynxPullToRefreshBox(
            isRefreshing = isPullRefreshingMain,
            onRefresh = { pullRefreshMain() },
            enabled = !isCleaningTemp && !anyQuickActionBusy && !isCompilingArt && confirmSpec == null && activeOverlay == MaintOverlay.None,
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
            // ── Live progress card for active quick maintenance ──
            item(key = "live_action_progress") {
                androidx.compose.animation.AnimatedVisibility(
                    visible = activeActionKey != null && !activeActionStatus.isNullOrBlank(),
                    enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
                ) {
                    Box(modifier = Modifier.padding(bottom = 10.dp)) {
                        LynxProgressCard(
                            title = activeActionKey?.let(::actionTitle) ?: L("Memproses…", "Working…"),
                            subtitle = activeActionStatus,
                            progress = null
                        )
                    }
                }
            }

            // ── Kondisi perangkat ──
            item(key = "res_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = L("Kondisi perangkat", "Device status"),
                                color = cs.onSurface,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (isRefreshingAll && !isLoadingSummary) {
                                LynxLivePulseDot(color = cs.primary, size = 7.dp)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val ramFreeGb = if (summary.memAvailableMb >= 0L) summary.memAvailableMb / 1024f else -1f
                            val ramTotalGb = if (summary.memTotalMb > 0L) summary.memTotalMb / 1024f else -1f
                            val ramFreeFrac = if (ramFreeGb >= 0f && ramTotalGb > 0f) {
                                (ramFreeGb / ramTotalGb).coerceIn(0f, 1f)
                            } else 0f

                            val swapPct = summary.swapUsedPct.coerceAtLeast(0)
                            val swapSub = if (swapCap.totalGb > 0f && swapCap.usedGb >= 0f) {
                                String.format(Locale.US, "%.1f / %.1f GB", swapCap.usedGb, swapCap.totalGb)
                            } else L("Terpakai", "Used")

                            val dataLow = summary.dataFreeGb in 0f..5f
                            val dataFreeFrac = if (summary.dataFreeGb >= 0f && summary.dataTotalGb > 0f) {
                                (summary.dataFreeGb / summary.dataTotalGb).coerceIn(0f, 1f)
                            } else 0f

                            MaintStatTile(
                                label = L("RAM bebas", "Free RAM"),
                                value = if (ramFreeGb >= 0f) String.format(Locale.US, "%.1f GB", ramFreeGb) else "—",
                                sub = if (ramTotalGb > 0f) {
                                    L("dari ${String.format(Locale.US, "%.0f", ramTotalGb)} GB", "of ${String.format(Locale.US, "%.0f", ramTotalGb)} GB")
                                } else {
                                    L("Sisa ruang", "Remaining")
                                },
                                progress = ramFreeFrac,
                                isLoading = isLoadingSummary,
                                loadingLabel = L("Memuat…", "Loading…"),
                                valueColor = cs.onSurface,
                                barColor = cs.primary,
                                modifier = Modifier.weight(1f)
                            )
                            MaintStatTile(
                                label = L("Swap terpakai", "Swap used"),
                                value = if (summary.swapUsedPct >= 0) "$swapPct%" else "—",
                                sub = swapSub,
                                progress = if (summary.swapUsedPct >= 0) (swapPct / 100f).coerceIn(0f, 1f) else 0f,
                                isLoading = isLoadingSummary,
                                loadingLabel = L("Memuat…", "Loading…"),
                                valueColor = cs.onSurface,
                                barColor = cs.primary,
                                modifier = Modifier.weight(1f)
                            )
                            MaintStatTile(
                                label = L("Penyimpanan", "Storage"),
                                value = if (summary.dataFreeGb >= 0f) String.format(Locale.US, "%.0f GB", summary.dataFreeGb) else "—",
                                sub = if (summary.dataTotalGb > 0f) {
                                    L("bebas dari ${String.format(Locale.US, "%.0f", summary.dataTotalGb)} GB", "free of ${String.format(Locale.US, "%.0f", summary.dataTotalGb)} GB")
                                } else {
                                    L("Ruang bebas", "Free space")
                                },
                                progress = dataFreeFrac,
                                isLoading = isLoadingSummary,
                                loadingLabel = L("Memuat…", "Loading…"),
                                valueColor = if (dataLow) sem.warn else sem.safe,
                                barColor = if (dataLow) sem.warn else sem.safe,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // ── Penyimpanan & memori ──
            item(key = "grp_storage") {
                SettingsGroupLabel(L("Penyimpanan & memori", "Storage & memory"))
                SettingsGroupCard {
                    MaintActionRow(
                        icon = Icons.Rounded.Storage,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Rapikan penyimpanan", "Trim storage"),
                        subtitle = if (activeActionKey == "fstrim" && !activeActionStatus.isNullOrBlank()) {
                            activeActionStatus.orEmpty()
                        } else {
                            L("Optimasi ruang penyimpanan utama", "Optimize primary storage space") + lastLabel("fstrim")
                        },
                        buttonLabel = L("Jalankan", "Run"),
                        isBusy = busyMap["fstrim"] == true,
                        isPrimaryTonal = true,
                        onClick = { runAction("fstrim") }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Rapikan memori", "Clean memory"),
                        subtitle = if (activeActionKey == "clean_memory_and_cache" && !activeActionStatus.isNullOrBlank()) {
                            activeActionStatus.orEmpty()
                        } else {
                            L("Kompaksi RAM & cache sementara", "RAM compaction & temporary cache") + lastLabel("clean_memory_and_cache")
                        },
                        buttonLabel = L("Rapikan", "Clean"),
                        isBusy = busyMap["clean_memory_and_cache"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "clean_memory_and_cache",
                                title = L("Rapikan memori?", "Clean memory?"),
                                body = L(
                                    "Merapikan alokasi RAM dan membersihkan cache sementara. Cache grafis game tetap disimpan.",
                                    "Compacts RAM allocation and clears temporary cache. Game graphics cache is kept."
                                ),
                                confirmLabel = L("Rapikan", "Clean"),
                                isDestructive = false
                            )
                        }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.FolderOpen,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Berkas sementara", "Temporary files"),
                        subtitle = when {
                            isCleaningTemp && tempCleanProgress != null -> {
                                val p = tempCleanProgress!!
                                L(
                                    "Membersihkan ${p.completedCount}/${p.total} · ${p.currentLabel}",
                                    "Cleaning ${p.completedCount}/${p.total} · ${p.currentLabel}"
                                )
                            }
                            isCleaningTemp -> L("Membersihkan berkas terpilih…", "Cleaning selected files…")
                            isScanningTemp -> tempScanProgress?.phase ?: L("Memindai cache & berkas sementara…", "Scanning caches & temp files…")
                            tempScan?.error != null -> tempScan?.error.orEmpty()
                            tempScan == null -> L("Ketuk Tinjau untuk memindai", "Tap Review to scan")
                            cleanableMb >= 0.1f -> L(
                                "Sekitar ${formatSizeMb(cleanableMb)} aman dibersihkan",
                                "About ${formatSizeMb(cleanableMb)} safe to remove"
                            ) + lastLabel("temp")
                            else -> L("Tidak ada berkas sementara", "No temporary files") + lastLabel("temp")
                        },
                        buttonLabel = L("Tinjau", "Review"),
                        isBusy = isScanningTemp || isCleaningTemp,
                        buttonEnabled = true,
                        isPrimaryTonal = false,
                        onClick = {
                            activeOverlay = MaintOverlay.TempCleaner
                            if (tempScan == null && !isScanningTemp) refreshTempScan()
                        }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.Bolt,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Kompilasi aplikasi (ART)", "App compilation (ART)"),
                        subtitle = when {
                            isCompilingArt && artProgress != null -> {
                                val p = artProgress!!
                                "${p.currentIndex}/${p.total} · ${p.currentAppName.ifBlank { L("Menyiapkan…", "Preparing…") }}"
                            }
                            isCompilingArt -> L("Mengompilasi aplikasi…", "Compiling apps…")
                            isScanningArt -> artScanProgress?.phase ?: L("Membaca status optimasi aplikasi…", "Reading app optimization status…")
                            artScan?.error != null -> artScan?.error.orEmpty()
                            artScan == null -> L("Ketuk Kelola untuk memindai", "Tap Manage to scan")
                            else -> L(
                                "$unoptArtCount belum optimal · $totalArtCount aplikasi",
                                "$unoptArtCount unoptimized · $totalArtCount apps"
                            ) + lastLabel("dexopt")
                        },
                        buttonLabel = L("Kelola", "Manage"),
                        isBusy = isScanningArt || isCompilingArt,
                        buttonEnabled = true,
                        isPrimaryTonal = false,
                        onClick = {
                            activeOverlay = MaintOverlay.ArtManager
                            if (artScan == null && !isScanningArt) refreshArtScan()
                        }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Cache shader GPU", "GPU shader cache"),
                        subtitle = if (activeActionKey == "clean_shader_cache" && !activeActionStatus.isNullOrBlank()) {
                            activeActionStatus.orEmpty()
                        } else {
                            L("Hapus blob shader lama setelah ganti renderer atau update", "Clear stale shader blobs after renderer changes or updates") + lastLabel("clean_shader_cache")
                        },
                        buttonLabel = L("Bersihkan", "Clear"),
                        isBusy = busyMap["clean_shader_cache"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "clean_shader_cache",
                                title = L("Bersihkan cache shader GPU?", "Clear GPU shader cache?"),
                                body = L(
                                    "Cache shader lama di aplikasi dan driver grafis dihapus agar dikompilasi ulang secara bersih. Pembukaan awal game bisa sedikit lebih lama pada sesi pertama.",
                                    "Stale shader caches in apps and graphics drivers are removed to rebuild cleanly. First game launch may take slightly longer."
                                ),
                                confirmLabel = L("Bersihkan", "Clear"),
                                isDestructive = true
                            )
                        }
                    )
                }
            }

            // ── Layanan & log ──
            item(key = "grp_services") {
                SettingsGroupLabel(L("Layanan & log", "Services & logs"))
                SettingsGroupCard {
                    MaintActionRow(
                        icon = Icons.Rounded.Refresh,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Mulai ulang audio", "Restart audio"),
                        subtitle = if (activeActionKey == "restart_audioserver" && !activeActionStatus.isNullOrBlank()) {
                            activeActionStatus.orEmpty()
                        } else {
                            L("Pulihkan suara saat audio terhenti", "Recover sound if audio stalls") + lastLabel("restart_audioserver")
                        },
                        buttonLabel = L("Mulai ulang", "Restart"),
                        isBusy = busyMap["restart_audioserver"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "restart_audioserver",
                                title = L("Mulai ulang layanan audio?", "Restart audio service?"),
                                body = L(
                                    "Suara yang sedang diputar akan berhenti sebentar lalu tersambung kembali.",
                                    "Playing audio pauses briefly while the audio service restarts."
                                ),
                                confirmLabel = L("Mulai ulang", "Restart"),
                                isDestructive = false
                            )
                        }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.Videocam,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Mulai ulang media", "Restart media"),
                        subtitle = if (activeActionKey == "restart_media" && !activeActionStatus.isNullOrBlank()) {
                            activeActionStatus.orEmpty()
                        } else {
                            L("Pulihkan layanan video & codec", "Recover video & codec services") + lastLabel("restart_media")
                        },
                        buttonLabel = L("Mulai ulang", "Restart"),
                        isBusy = busyMap["restart_media"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "restart_media",
                                title = L("Mulai ulang layanan media?", "Restart media services?"),
                                body = L(
                                    "Pemutaran video dan kamera yang aktif akan berhenti sementara saat layanan media dimulai ulang.",
                                    "Active video playback and camera streams pause briefly while media services restart."
                                ),
                                confirmLabel = L("Mulai ulang", "Restart"),
                                isDestructive = false
                            )
                        }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.Terminal,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Bersihkan log sistem", "Clear system logs"),
                        subtitle = if (activeActionKey == "flush_logs" && !activeActionStatus.isNullOrBlank()) {
                            activeActionStatus.orEmpty()
                        } else {
                            L("Hapus catatan sistem & aplikasi saat ini", "Clear current system & app records") + lastLabel("flush_logs")
                        },
                        buttonLabel = L("Bersihkan", "Clear"),
                        isBusy = busyMap["flush_logs"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "flush_logs",
                                title = L("Bersihkan log sistem?", "Clear system logs?"),
                                body = L(
                                    "Catatan sistem dan riwayat log aplikasi saat ini akan dihapus.",
                                    "Current system and app log records will be cleared."
                                ),
                                hint = L(
                                    "Saran: ekspor paket diagnostik terlebih dahulu jika Anda sedang menyelidiki masalah.",
                                    "Tip: export a diagnostic package first if you are investigating an issue."
                                ),
                                confirmLabel = L("Bersihkan", "Clear"),
                                isDestructive = true
                            )
                        }
                    )
                }
            }

            // ── Pemulihan ──
            item(key = "grp_recovery") {
                SettingsGroupLabel(L("Pemulihan", "Recovery"))
                SettingsGroupCard {
                    MaintActionRow(
                        icon = Icons.Rounded.RestartAlt,
                        iconTint = sem.warn,
                        title = L("Reset parameter kernel", "Reset kernel parameters"),
                        subtitle = if (activeActionKey == "reset_to_stock" && !activeActionStatus.isNullOrBlank()) {
                            activeActionStatus.orEmpty()
                        } else {
                            L("Pulihkan prosesor, grafis, suhu & penyimpanan", "Restore processor, graphics, thermal & storage") + lastLabel("reset_to_stock")
                        },
                        buttonLabel = L("Reset", "Reset"),
                        isBusy = busyMap["reset_to_stock"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "reset_to_stock",
                                title = L("Reset parameter kernel?", "Reset kernel parameters?"),
                                body = L(
                                    "Setelan prosesor, grafis, suhu, dan penyimpanan yang dikelola Lynx dikembalikan ke bawaan perangkat. Skrip boot dan partisi sistem tidak diubah.",
                                    "Processor, graphics, thermal, and storage settings managed by Lynx revert to defaults. Boot scripts and system partitions are untouched."
                                ),
                                confirmLabel = L("Reset", "Reset"),
                                isDestructive = false
                            )
                        }
                    )
                }
                Text(
                    text = L(
                        "Riwayat gangguan dan paket diagnostik tersedia di Alat → Pusat log & diagnostik.",
                        "Crash history and diagnostic archives are available under Tools → Log center."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 11.4.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
                )
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(36.dp).navigationBarsPadding())
            }
        }
        }
    }

    // ── Confirmation Modal Bottom Sheet ──
    confirmSpec?.let { spec ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { confirmSpec = null },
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(spec.title, color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = spec.body,
                            color = cs.onSurfaceVariant,
                            fontSize = 12.8.sp,
                            lineHeight = 18.sp
                        )
                        if (!spec.hint.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.primaryContainer.copy(alpha = 0.48f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = spec.hint,
                                    color = cs.onPrimaryContainer,
                                    fontSize = 11.6.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { confirmSpec = null },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = settingsControlTrackColor(),
                            contentColor = cs.onSurface
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                    ) {
                        Text(L("Batal", "Cancel"), fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            val act = spec.action
                            confirmSpec = null
                            runAction(act)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (spec.isDestructive) cs.error else cs.primary,
                            contentColor = if (spec.isDestructive) cs.onError else cs.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                    ) {
                        Text(spec.confirmLabel, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // ── Full-Screen Overlays ──
    when (val ov = activeOverlay) {
        MaintOverlay.None -> Unit

        MaintOverlay.TempCleaner -> {
            TempCleanerOverlay(
                scan = tempScan,
                isScanning = isScanningTemp,
                scanProgress = tempScanProgress,
                isCleaning = isCleaningTemp,
                cleanProgress = tempCleanProgress,
                isPullRefreshing = isPullRefreshingTemp,
                pullRefreshEnabled = !isCleaningTemp && !anyQuickActionBusy && !isCompilingArt && !isScanningTemp,
                onPullRefresh = { pullRefreshTemp() },
                selectedTab = tempTab,
                onTabChange = { tempTab = it },
                query = tempQuery,
                onQueryChange = { tempQuery = it },
                minMb = tempMinMb,
                onToggleMinMb = { tempMinMb = if (tempMinMb > 0) 0 else 1 },
                ageFilter = tempAgeFilter,
                onAgeFilterChange = { tempAgeFilter = it },
                onRefresh = { refreshTempScan() },
                onToggleApp = { id, checked ->
                    val current = tempScan ?: return@TempCleanerOverlay
                    tempScan = current.copy(
                        appCaches = current.appCaches.map {
                            if (it.id == id && !it.isRunning && !it.isWhitelisted) it.copy(selected = checked) else it
                        }
                    )
                },
                onToggleFile = { id, checked ->
                    val current = tempScan ?: return@TempCleanerOverlay
                    tempScan = current.copy(
                        otherFiles = current.otherFiles.map { if (it.id == id) it.copy(selected = checked) else it }
                    )
                },
                onSelectAllVisible = { targetIds, isAppTab, checked ->
                    val current = tempScan ?: return@TempCleanerOverlay
                    tempScan = if (isAppTab) {
                        current.copy(
                            appCaches = current.appCaches.map {
                                if (it.id in targetIds && !it.isRunning && !it.isWhitelisted) it.copy(selected = checked) else it
                            }
                        )
                    } else {
                        current.copy(
                            otherFiles = current.otherFiles.map {
                                if (it.id in targetIds) it.copy(selected = checked) else it
                            }
                        )
                    }
                },
                onOpenAppDetail = { entry -> activeOverlay = MaintOverlay.AppCacheDetailView(entry) },
                onOpenFilePreview = { entry -> activeOverlay = MaintOverlay.FilePreviewView(entry) },
                onCleanSelected = {
                    val current = tempScan ?: return@TempCleanerOverlay
                    val targetApps = current.appCaches.filter { it.selected && !it.isRunning && !it.isWhitelisted }
                    val targetFiles = current.otherFiles.filter { it.selected }
                    if (targetApps.isEmpty() && targetFiles.isEmpty()) return@TempCleanerOverlay
                    isCleaningTemp = true
                    tempCleanProgress = TempCleanProgress(0, targetApps.size + targetFiles.size, "")
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.cleanSelectedTargets(
                            context = context,
                            apps = targetApps,
                            files = targetFiles,
                            knownUserIds = current.userIds,
                            english = en,
                            onProgress = { p -> scope.launch { tempCleanProgress = p } }
                        )
                        isCleaningTemp = false
                        tempCleanProgress = null
                        lastRunMap["temp"] = SystemMaintenanceToolsRepository.recordLastRun(context, "temp")
                        val freedMb = (if (res.freedBytesReported > 0L) res.freedBytesReported else res.statFsDeltaBytes) / (1024f * 1024f)
                        val skipTotal = res.skippedActiveApps + res.skippedWhitelistedApps
                        val msg = buildString {
                            append(L("Dibebaskan ${formatSizeMb(freedMb)}", "Freed ${formatSizeMb(freedMb)}"))
                            if (skipTotal > 0) append(L(" · $skipTotal aplikasi dilewati", " · $skipTotal skipped"))
                            if (res.errors.isNotEmpty()) append(L(" · ${res.errors.size} gagal", " · ${res.errors.size} failed"))
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        refreshSummary()
                        refreshTempScan()
                    }
                },
                onDismiss = { if (!isCleaningTemp) activeOverlay = MaintOverlay.None },
                en = en,
                L = ::L
            )
        }

        is MaintOverlay.AppCacheDetailView -> {
            val latestEntry = tempScan?.appCaches?.firstOrNull { it.id == ov.entry.id } ?: ov.entry
            val showProfile = (tempScan?.userIds?.size ?: 1) > 1 || latestEntry.userId != 0
            AppCacheDetailOverlay(
                entry = latestEntry,
                showProfile = showProfile,
                isCleaning = isCleaningTemp,
                onToggleWhitelist = { skip ->
                    SystemMaintenanceToolsRepository.setAppWhitelisted(context, latestEntry.packageName, latestEntry.userId, skip)
                    tempScan = tempScan?.let { scan ->
                        scan.copy(
                            appCaches = scan.appCaches.map {
                                if (it.id == latestEntry.id) {
                                    it.copy(isWhitelisted = skip, selected = if (skip) false else it.selected)
                                } else it
                            }
                        )
                    }
                },
                onOpenAppInfo = {
                    runCatching {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", latestEntry.packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }.onFailure {
                        Toast.makeText(context, L("Tidak dapat membuka Info aplikasi.", "Unable to open App info."), Toast.LENGTH_SHORT).show()
                    }
                },
                onCleanSingle = {
                    val current = tempScan ?: return@AppCacheDetailOverlay
                    isCleaningTemp = true
                    tempCleanProgress = TempCleanProgress(0, 1, latestEntry.appName)
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.cleanSelectedTargets(
                            context = context,
                            apps = listOf(latestEntry),
                            files = emptyList(),
                            knownUserIds = current.userIds,
                            english = en,
                            onProgress = { p -> scope.launch { tempCleanProgress = p } }
                        )
                        isCleaningTemp = false
                        tempCleanProgress = null
                        lastRunMap["temp"] = SystemMaintenanceToolsRepository.recordLastRun(context, "temp")
                        val freedMb = res.freedBytesReported / (1024f * 1024f)
                        Toast.makeText(
                            context,
                            when {
                                res.skippedActiveApps > 0 -> L("${latestEntry.appName} sedang aktif, dilewati.", "${latestEntry.appName} is active, skipped.")
                                res.skippedWhitelistedApps > 0 -> L("${latestEntry.appName} masuk daftar lewati.", "${latestEntry.appName} is whitelisted.")
                                else -> L("Cache ${latestEntry.appName} dihapus (${formatSizeMb(freedMb)})", "Cleared ${latestEntry.appName} cache (${formatSizeMb(freedMb)})")
                            },
                            Toast.LENGTH_LONG
                        ).show()
                        refreshSummary()
                        refreshTempScan()
                        activeOverlay = MaintOverlay.TempCleaner
                    }
                },
                onBack = { if (!isCleaningTemp) activeOverlay = MaintOverlay.TempCleaner },
                L = ::L
            )
        }

        is MaintOverlay.FilePreviewView -> {
            FilePreviewOverlay(
                entry = ov.entry,
                userIds = tempScan?.userIds ?: listOf(0),
                isDeleting = isCleaningTemp,
                en = en,
                onDeleteSingle = {
                    val current = tempScan ?: return@FilePreviewOverlay
                    isCleaningTemp = true
                    tempCleanProgress = TempCleanProgress(0, 1, ov.entry.name)
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.cleanSelectedTargets(
                            context = context,
                            apps = emptyList(),
                            files = listOf(ov.entry),
                            knownUserIds = current.userIds,
                            english = en,
                            onProgress = { p -> scope.launch { tempCleanProgress = p } }
                        )
                        isCleaningTemp = false
                        tempCleanProgress = null
                        lastRunMap["temp"] = SystemMaintenanceToolsRepository.recordLastRun(context, "temp")
                        val ok = res.cleanedFiles > 0
                        Toast.makeText(
                            context,
                            if (ok) L("${ov.entry.name} dihapus (${formatSizeMb(ov.entry.sizeMb)})", "Deleted ${ov.entry.name} (${formatSizeMb(ov.entry.sizeMb)})")
                            else L("Berkas dilewati atau gagal dihapus.", "File was skipped or failed to delete."),
                            Toast.LENGTH_LONG
                        ).show()
                        refreshSummary()
                        refreshTempScan()
                        activeOverlay = MaintOverlay.TempCleaner
                    }
                },
                onBack = { if (!isCleaningTemp) activeOverlay = MaintOverlay.TempCleaner },
                L = ::L
            )
        }

        MaintOverlay.ArtManager -> {
            ArtCompilerOverlay(
                scan = artScan,
                isScanning = isScanningArt,
                scanProgress = artScanProgress,
                isCompiling = isCompilingArt,
                isPullRefreshing = isPullRefreshingArt,
                pullRefreshEnabled = !isCleaningTemp && !anyQuickActionBusy && !isCompilingArt && !isScanningArt,
                onPullRefresh = { pullRefreshArt() },
                progress = artProgress,
                selectedProfile = artProfile,
                onProfileChange = { artProfile = it },
                selectedTab = artTab,
                onTabChange = { artTab = it },
                query = artQuery,
                onQueryChange = { artQuery = it },
                onRefresh = { refreshArtScan() },
                onTogglePackage = { pkg, checked ->
                    val current = artScan ?: return@ArtCompilerOverlay
                    artScan = current.copy(
                        packages = current.packages.map { if (it.packageName == pkg) it.copy(selected = checked) else it }
                    )
                },
                onSelectAllVisible = { visiblePkgs, checked ->
                    val current = artScan ?: return@ArtCompilerOverlay
                    artScan = current.copy(
                        packages = current.packages.map { if (it.packageName in visiblePkgs) it.copy(selected = checked) else it }
                    )
                },
                onOpenDetail = { entry -> activeOverlay = MaintOverlay.ArtDetailView(entry) },
                onStartCompile = {
                    val current = artScan ?: return@ArtCompilerOverlay
                    val targets = current.packages.filter { it.selected }
                    if (targets.isEmpty() || isCompilingArt) return@ArtCompilerOverlay
                    artCancelFlag.set(false)
                    isCompilingArt = true
                    artProgress = ArtCompileProgress(1, 0, targets.size, "", "", 0, 0)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.compilePackages(
                            packages = targets,
                            profile = artProfile,
                            onProgress = { p -> scope.launch { artProgress = p } },
                            isCancelled = { artCancelFlag.get() },
                            english = en
                        )
                        isCompilingArt = false
                        artProgress = null
                        if (res.succeeded > 0) {
                            lastRunMap["dexopt"] = SystemMaintenanceToolsRepository.recordLastRun(context, "dexopt")
                        }
                        val modeLbl = artModeLabel(res.profile, en)
                        val msg = when {
                            res.cancelled -> L(
                                "Kompilasi dihentikan (${res.succeeded}/${res.totalTargeted} selesai)",
                                "Compilation stopped (${res.succeeded}/${res.totalTargeted} done)"
                            )
                            res.failed > 0 -> L(
                                "${res.succeeded} berhasil, ${res.failed} gagal ($modeLbl)",
                                "${res.succeeded} succeeded, ${res.failed} failed ($modeLbl)"
                            )
                            res.profile == "reset" -> L(
                                "${res.succeeded} aplikasi dikembalikan ke bawaan",
                                "${res.succeeded} apps reset to default"
                            )
                            else -> L(
                                "${res.succeeded} aplikasi dikompilasi ($modeLbl)",
                                "${res.succeeded} apps compiled ($modeLbl)"
                            )
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        refreshSummary()
                        refreshArtScan()
                    }
                },
                onStopCompile = {
                    artCancelFlag.set(true)
                },
                onDismiss = {
                    if (isCompilingArt) {
                        artCancelFlag.set(true)
                    } else {
                        activeOverlay = MaintOverlay.None
                    }
                },
                en = en,
                L = ::L
            )
        }

        is MaintOverlay.ArtDetailView -> {
            val latest = artScan?.packages?.firstOrNull { it.packageName == ov.entry.packageName } ?: ov.entry
            ArtDetailOverlay(
                entry = latest,
                activeProfile = artProfile,
                batteryPct = artScan?.batteryPct ?: -1,
                isCompiling = isCompilingArt,
                activeAction = activeDetailAction,
                onCompileSingle = { mode ->
                    if (isCompilingArt) return@ArtDetailOverlay
                    artCancelFlag.set(false)
                    isCompilingArt = true
                    activeDetailAction = if (mode == "reset") "reset" else "compile"
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.compilePackages(
                            packages = listOf(latest),
                            profile = mode,
                            onProgress = { },
                            isCancelled = { artCancelFlag.get() },
                            english = en
                        )
                        val refreshed = SystemMaintenanceToolsRepository.readSingleArtStatus(latest.packageName)
                        isCompilingArt = false
                        activeDetailAction = null
                        if (res.succeeded > 0) {
                            lastRunMap["dexopt"] = SystemMaintenanceToolsRepository.recordLastRun(context, "dexopt")
                        }
                        if (refreshed != null) {
                            artScan = artScan?.let { scan ->
                                scan.copy(
                                    packages = scan.packages.map {
                                        if (it.packageName == latest.packageName) {
                                            it.copy(
                                                compilerFilter = refreshed.first,
                                                reason = refreshed.second,
                                                odexBytes = if (refreshed.third > 0L) refreshed.third else it.odexBytes
                                            )
                                        } else it
                                    }
                                )
                            }
                        }
                        val statusLbl = artFilterLabel(refreshed?.first ?: mode, en)
                        Toast.makeText(
                            context,
                            if (res.succeeded > 0) {
                                if (mode == "reset") L("${latest.appName} dikembalikan ke bawaan", "${latest.appName} reset to default")
                                else L("${latest.appName} → $statusLbl", "${latest.appName} → $statusLbl")
                            } else {
                                res.errors.firstOrNull().orEmpty().ifBlank {
                                    L("Gagal mengompilasi aplikasi.", "Failed to compile app.")
                                }
                            },
                            Toast.LENGTH_LONG
                        ).show()
                        refreshSummary()
                    }
                },
                onBack = { if (!isCompilingArt) activeOverlay = MaintOverlay.ArtManager },
                en = en,
                L = ::L
            )
        }
    }
}

// ============================================================
//  OVERLAY A: PRECISION TEMP CLEANER
// ============================================================

@Composable
private fun TempCleanerOverlay(
    scan: TempScanResult?,
    isScanning: Boolean,
    scanProgress: TempScanProgress?,
    isCleaning: Boolean,
    cleanProgress: TempCleanProgress?,
    isPullRefreshing: Boolean,
    pullRefreshEnabled: Boolean,
    onPullRefresh: () -> Unit,
    selectedTab: Int,
    onTabChange: (Int) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    minMb: Int,
    onToggleMinMb: () -> Unit,
    ageFilter: String,
    onAgeFilterChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onToggleApp: (String, Boolean) -> Unit,
    onToggleFile: (String, Boolean) -> Unit,
    onSelectAllVisible: (Set<String>, Boolean, Boolean) -> Unit,
    onOpenAppDetail: (TempAppCacheEntry) -> Unit,
    onOpenFilePreview: (TempOtherFileEntry) -> Unit,
    onCleanSelected: () -> Unit,
    onDismiss: () -> Unit,
    en: Boolean,
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val allApps = scan?.appCaches.orEmpty()
    val allFiles = scan?.otherFiles.orEmpty()
    val showProfileLabel = (scan?.userIds?.size ?: 1) > 1
    val q = query.trim().lowercase(Locale.ROOT)
    val minBytes = minMb * 1024L * 1024L

    val visibleApps = remember(allApps, q, minBytes) {
        allApps.filter {
            it.cleanableBytes >= minBytes &&
                (q.isEmpty() || it.appName.lowercase(Locale.ROOT).contains(q) || it.packageName.lowercase(Locale.ROOT).contains(q))
        }
    }
    val visibleFiles = remember(allFiles, ageFilter) {
        val minAge = ageFilter.toIntOrNull() ?: 0
        allFiles.filter { it.ageDays >= minAge }
    }

    val isAppTab = selectedTab == 0
    val selectableApps = visibleApps.filter { !it.isRunning && !it.isWhitelisted }
    val allVisibleChecked = if (isAppTab) {
        selectableApps.isNotEmpty() && selectableApps.all { it.selected }
    } else {
        visibleFiles.isNotEmpty() && visibleFiles.all { it.selected }
    }

    val selApps = allApps.filter { it.selected && !it.isRunning && !it.isWhitelisted }
    val selFiles = allFiles.filter { it.selected }
    val totalSelCount = selApps.size + selFiles.size
    val totalSelMb = (selApps.sumOf { it.cleanableBytes } + selFiles.sumOf { it.sizeBytes }) / (1024f * 1024f)
    val hideCounts = isScanning && scan == null

    LynxFullScreenOverlay(
        title = L("Cache & berkas sementara", "Cache & temporary files"),
        subtitle = L("Pemeliharaan sistem", "System maintenance"),
        onDismiss = onDismiss,
        scrollableBody = false,
        actions = {
            IconButton(
                onClick = onRefresh,
                enabled = !isScanning && !isCleaning,
                modifier = Modifier.size(44.dp)
            ) {
                MaintRefreshIcon(
                    isSpinning = isScanning,
                    contentDescription = L("Pindai ulang", "Rescan"),
                    tint = if (isScanning) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onDismiss,
                    enabled = !isCleaning,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = settingsControlTrackColor(),
                        contentColor = cs.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.42f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Tutup", "Close"), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onCleanSelected,
                    enabled = totalSelCount > 0 && !isCleaning && !isScanning,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.58f).defaultMinSize(minHeight = 46.dp)
                ) {
                    if (isCleaning) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L("Membersihkan…", "Cleaning…"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    } else {
                        Text(
                            text = if (totalSelCount > 0) {
                                L("Hapus $totalSelCount item (${formatSizeMb(totalSelMb)})", "Delete $totalSelCount (${formatSizeMb(totalSelMb)})")
                            } else {
                                L("Hapus terpilih", "Delete selected")
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LynxIndeterminateStrip(visible = isScanning || isCleaning)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Multi-item clean progress card
                AnimatedVisibility(
                    visible = isCleaning && cleanProgress != null,
                    enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
                ) {
                    val p = cleanProgress
                    if (p != null) {
                        val frac = if (p.completedCount > 0 && p.total > 0) {
                            (p.completedCount.toFloat() / p.total).coerceIn(0f, 1f)
                        } else null
                        LynxProgressCard(
                            title = L("Membersihkan berkas sementara…", "Cleaning temporary files…"),
                            subtitle = if (p.currentLabel.isNotBlank()) {
                                "${p.completedCount}/${p.total} · ${p.currentLabel}"
                            } else {
                                L("Menyiapkan pembersihan…", "Preparing cleanup…")
                            },
                            progress = frac
                        )
                    }
                }

                // Segmented control
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = settingsControlTrackColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MaintSegmentButton(
                            label = if (hideCounts) L("Cache aplikasi", "App cache") else L("Cache aplikasi (${allApps.size})", "App cache (${allApps.size})"),
                            selected = isAppTab,
                            onClick = { onTabChange(0) },
                            modifier = Modifier.weight(1f)
                        )
                        MaintSegmentButton(
                            label = if (hideCounts) L("Berkas lain", "Other files") else L("Berkas lain (${allFiles.size})", "Other files (${allFiles.size})"),
                            selected = !isAppTab,
                            onClick = { onTabChange(1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (isAppTab) {
                    MaintSearchBox(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = L("Cari aplikasi…", "Search apps…")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = selectableApps.isNotEmpty() && !isCleaning && !isScanning) {
                                    onSelectAllVisible(selectableApps.map { it.id }.toSet(), true, !allVisibleChecked)
                                }
                                .padding(end = 8.dp)
                        ) {
                            Checkbox(
                                checked = allVisibleChecked,
                                onCheckedChange = if (selectableApps.isNotEmpty() && !isCleaning && !isScanning) {
                                    { onSelectAllVisible(selectableApps.map { it.id }.toSet(), true, it) }
                                } else null,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(L("Pilih semua", "Select all"), color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1)
                        }
                        MaintPillToggle(
                            label = if (minMb > 0) "≥ 1 MB" else L("Semua ukuran", "All sizes"),
                            active = minMb > 0,
                            onClick = onToggleMinMb
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).guardParentPagerSwipe().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "all" to L("Semua", "All"),
                                "7" to L("> 7 hari", "> 7d"),
                                "30" to L("> 30 hari", "> 30d")
                            ).forEach { (key, lbl) ->
                                MaintPillToggle(
                                    label = lbl,
                                    active = ageFilter == key,
                                    onClick = { onAgeFilterChange(key) }
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = visibleFiles.isNotEmpty() && !isCleaning && !isScanning) {
                                    onSelectAllVisible(visibleFiles.map { it.id }.toSet(), false, !allVisibleChecked)
                                }
                                .padding(start = 6.dp, end = 4.dp)
                        ) {
                            Checkbox(
                                checked = allVisibleChecked,
                                onCheckedChange = if (visibleFiles.isNotEmpty() && !isCleaning && !isScanning) {
                                    { onSelectAllVisible(visibleFiles.map { it.id }.toSet(), false, it) }
                                } else null,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(L("Pilih semua", "Select all"), color = cs.onSurfaceVariant, fontSize = 11.5.sp, maxLines = 1)
                        }
                    }
                }

                when {
                    isScanning -> {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LynxProgressCard(
                                title = L("Memindai berkas sementara…", "Scanning temporary files…"),
                                subtitle = scanProgress?.phase ?: L("Memeriksa cache aplikasi & berkas sisa…", "Checking app caches & leftover files…"),
                                progress = scanProgress?.fraction
                            )
                            LynxSkeletonList(rowCount = 6, showIcon = isAppTab)
                        }
                    }

                    scan?.error != null -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            MaintErrorRetryCard(
                                message = scan.error,
                                retryLabel = L("Coba lagi", "Retry"),
                                onRetry = onRefresh
                            )
                        }
                    }

                    else -> {
                        LynxPullToRefreshBox(
                            isRefreshing = isPullRefreshing,
                            onRefresh = onPullRefresh,
                            enabled = pullRefreshEnabled,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = settingsSheetCardColor(),
                                border = if (LocalLynxThemeDark.current) null else BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f)),
                                modifier = Modifier.fillMaxSize()
                            ) {
                            if (isAppTab) {
                                if (visibleApps.isEmpty()) {
                                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                        Text(L("Tidak ada cache aplikasi yang cocok.", "No matching app caches."), color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)
                                    ) {
                                        itemsIndexed(visibleApps, key = { _, item -> item.id }) { idx, item ->
                                            if (idx > 0) SettingsInsetDivider(startPadding = 48.dp)
                                            val locked = item.isRunning || item.isWhitelisted
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 56.dp)
                                                    .alpha(if (item.isWhitelisted) 0.68f else 1f)
                                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Checkbox(
                                                    checked = item.selected && !locked,
                                                    enabled = !locked && !isCleaning,
                                                    onCheckedChange = { onToggleApp(item.id, it) },
                                                    colors = CheckboxDefaults.colors(checkedColor = cs.primary),
                                                    modifier = Modifier.size(44.dp)
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { onOpenAppDetail(item) }
                                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    AppIconImage(
                                                        packageName = item.packageName,
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(RoundedCornerShape(9.dp))
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                        ) {
                                                            Text(
                                                                text = item.appName,
                                                                color = cs.onSurface,
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f, fill = false)
                                                            )
                                                            if (item.isRunning) {
                                                                MaintBadgePill(
                                                                    label = L("Aktif", "Active"),
                                                                    bg = sem.warnContainer,
                                                                    fg = sem.onWarnContainer
                                                                )
                                                            }
                                                            if (item.isWhitelisted) {
                                                                MaintBadgePill(
                                                                    label = L("Dilewati", "Skipped"),
                                                                    bg = settingsControlTrackColor(),
                                                                    fg = cs.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                        val meta = buildString {
                                                            append("${item.fileCount} ${L("berkas", "files")}")
                                                            if (showProfileLabel || item.userId != 0) {
                                                                append(" · ${userProfileLabel(item.userId, en)}")
                                                            }
                                                            if (item.shaderBytes > 0L) {
                                                                append(" · ${L("cache grafis disimpan", "graphics cache kept")}")
                                                            }
                                                        }
                                                        Text(
                                                            text = meta,
                                                            color = cs.onSurfaceVariant,
                                                            fontSize = 10.6.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = formatSizeMb(item.cleanableMb),
                                                        color = cs.onSurface,
                                                        fontSize = 11.6.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                        contentDescription = null,
                                                        tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                if (visibleFiles.isEmpty()) {
                                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                        Text(L("Tidak ada berkas untuk filter umur ini.", "No files match this age filter."), color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)
                                    ) {
                                        itemsIndexed(visibleFiles, key = { _, item -> item.id }) { idx, file ->
                                            if (idx > 0) SettingsInsetDivider(startPadding = 48.dp)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 56.dp)
                                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Checkbox(
                                                    checked = file.selected,
                                                    enabled = !isCleaning,
                                                    onCheckedChange = { onToggleFile(file.id, it) },
                                                    colors = CheckboxDefaults.colors(checkedColor = cs.primary),
                                                    modifier = Modifier.size(44.dp)
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { onOpenFilePreview(file) }
                                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                        ) {
                                                            Text(
                                                                text = file.name,
                                                                color = cs.onSurface,
                                                                fontSize = 12.6.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f, fill = false)
                                                            )
                                                            file.badgeType?.let { badge ->
                                                                MaintBadgePill(
                                                                    label = badge.label(en),
                                                                    bg = sem.warnContainer,
                                                                    fg = sem.onWarnContainer
                                                                )
                                                            }
                                                        }
                                                        Text(
                                                            text = "${file.groupKey.label(en)} · ${formatAgeDays(file.ageDays, en)}",
                                                            color = cs.onSurfaceVariant,
                                                            fontSize = 10.6.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = formatSizeMb(file.sizeMb),
                                                        color = cs.onSurface,
                                                        fontSize = 11.6.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                        contentDescription = null,
                                                        tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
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

                Text(
                    text = if (isAppTab) {
                        L(
                            "Login, database, Cookies WebView, dan cache grafis sistem tidak dihapus.",
                            "Logins, databases, WebView cookies, and system graphics cache are kept."
                        )
                    } else {
                        L(
                            "Berkas sementara sistem tidak dicentang otomatis. Ketuk baris untuk pratinjau aman sebelum menghapus.",
                            "System temp files are unchecked by default. Tap a row to preview safely before deleting."
                        )
                    },
                    color = cs.onSurfaceVariant,
                    fontSize = 10.8.sp,
                    lineHeight = 14.5.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }
}

// ============================================================
//  OVERLAY B: DETAIL CACHE APP
// ============================================================

@Composable
private fun AppCacheDetailOverlay(
    entry: TempAppCacheEntry,
    showProfile: Boolean,
    isCleaning: Boolean,
    onToggleWhitelist: (Boolean) -> Unit,
    onOpenAppInfo: () -> Unit,
    onCleanSingle: () -> Unit,
    onBack: () -> Unit,
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val context = LocalContext.current
    val en = AppLocale.isEnglish(context)
    var detail by remember(entry.id) { mutableStateOf<AppCacheDetail?>(null) }
    var loading by remember(entry.id) { mutableStateOf(true) }

    LaunchedEffect(entry.id) {
        loading = true
        detail = SystemMaintenanceToolsRepository.inspectAppCache(entry.packageName, entry.userId)
        loading = false
    }

    val subText = if (showProfile) {
        "${entry.packageName} · ${userProfileLabel(entry.userId, en)}"
    } else {
        entry.packageName
    }

    LynxFullScreenOverlay(
        title = entry.appName,
        subtitle = subText,
        showBackArrow = true,
        onDismiss = onBack,
        scrollableBody = true,
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onBack,
                    enabled = !isCleaning,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = settingsControlTrackColor(),
                        contentColor = cs.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.42f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Kembali", "Back"), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onCleanSingle,
                    enabled = !isCleaning && !entry.isRunning && !entry.isWhitelisted && entry.cleanableBytes > 0L,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.58f).defaultMinSize(minHeight = 46.dp)
                ) {
                    if (isCleaning) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L("Membersihkan…", "Cleaning…"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    } else {
                        Text(
                            L("Hapus (${formatSizeMb(entry.cleanableMb)})", "Clear (${formatSizeMb(entry.cleanableMb)})"),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimatedVisibility(
                visible = isCleaning,
                enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
            ) {
                LynxProgressCard(
                    title = L("Membersihkan cache…", "Clearing cache…"),
                    subtitle = entry.appName,
                    progress = null
                )
            }

            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppIconImage(entry.packageName, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.appName, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                subText,
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    SettingsInsetDivider(fullWidth = true)
                    MaintKvRow(L("Cache internal", "Internal cache"), formatSizeMb((detail?.internalBytes ?: entry.internalBytes) / (1024f * 1024f)))
                    MaintKvRow(L("Cache eksternal", "External cache"), formatSizeMb((detail?.externalBytes ?: entry.externalBytes) / (1024f * 1024f)))
                    val wvBytes = detail?.webviewBytes ?: entry.webviewBytes
                    if (wvBytes > 0L) {
                        MaintKvRow("WebView", formatSizeMb(wvBytes / (1024f * 1024f)))
                    }
                    val shBytes = detail?.shaderBytes ?: entry.shaderBytes
                    if (shBytes > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(L("Cache grafis", "Graphics cache"), color = cs.onSurfaceVariant, fontSize = 12.sp)
                            MaintBadgePill(
                                label = "${formatSizeMb(shBytes / (1024f * 1024f))} · ${L("disimpan", "kept")}",
                                bg = sem.safeContainer,
                                fg = sem.onSafeContainer
                            )
                        }
                    }
                }
            }

            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(L("Selalu lewati", "Always skip"), color = cs.onSurface, fontSize = 13.4.sp, fontWeight = FontWeight.Medium)
                            Text(L("Kecualikan aplikasi ini saat pembersihan", "Exclude this app from cleaning"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                        }
                        Switch(checked = entry.isWhitelisted, onCheckedChange = onToggleWhitelist)
                    }
                    SettingsInsetDivider(fullWidth = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenAppInfo)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(L("Info aplikasi sistem", "System app info"), color = cs.primary, fontSize = 13.2.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Text(
                text = L("Isi folder cache (${entry.fileCount} berkas)", "Cache contents (${entry.fileCount} files)"),
                color = cs.onSurface,
                fontSize = 12.6.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            when {
                loading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LynxProgressCard(
                        title = L("Memeriksa rincian cache…", "Inspecting cache details…"),
                        subtitle = entry.appName,
                        progress = null
                    )
                    LynxSkeletonList(rowCount = 4, showIcon = false)
                }

                detail?.entries.isNullOrEmpty() -> Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        L("Tidak ada subfolder yang dapat dirinci.", "No subfolders available to inspect."),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }

                else -> Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        detail!!.entries.forEachIndexed { idx, (label, bytes) ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    label,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.2.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Text(
                                    formatSizeMb(bytes / (1024f * 1024f)),
                                    color = cs.onSurface,
                                    fontSize = 11.2.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================
//  OVERLAY C: FILE PREVIEW
// ============================================================

@Composable
private fun FilePreviewOverlay(
    entry: TempOtherFileEntry,
    userIds: Collection<Int>,
    isDeleting: Boolean,
    en: Boolean,
    onDeleteSingle: () -> Unit,
    onBack: () -> Unit,
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    var preview by remember(entry.path) { mutableStateOf("") }
    var loading by remember(entry.path) { mutableStateOf(true) }

    LaunchedEffect(entry.path) {
        loading = true
        preview = SystemMaintenanceToolsRepository.previewTempFile(entry.path, userIds, english = en)
        loading = false
    }

    LynxFullScreenOverlay(
        title = entry.name,
        subtitle = entry.groupKey.label(en),
        showBackArrow = true,
        onDismiss = onBack,
        scrollableBody = true,
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onBack,
                    enabled = !isDeleting,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = settingsControlTrackColor(),
                        contentColor = cs.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.42f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Kembali", "Back"), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onDeleteSingle,
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.58f).defaultMinSize(minHeight = 46.dp)
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onError, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L("Menghapus…", "Deleting…"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    } else {
                        Text(L("Hapus berkas", "Delete file"), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimatedVisibility(
                visible = isDeleting,
                enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
            ) {
                LynxProgressCard(
                    title = L("Menghapus berkas…", "Deleting file…"),
                    subtitle = entry.name,
                    progress = null,
                    accentColor = cs.error
                )
            }

            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L("Lokasi", "Location"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                    Text(entry.path, color = cs.onSurface, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    SettingsInsetDivider(fullWidth = true)
                    MaintKvRow(
                        L("Ukuran · Umur", "Size · Age"),
                        "${formatSizeMb(entry.sizeMb)} · ${formatAgeDays(entry.ageDays, en)}"
                    )
                    entry.badgeType?.let { badge ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Status", color = cs.onSurfaceVariant, fontSize = 12.sp)
                            MaintBadgePill(
                                label = badge.label(en),
                                bg = sem.warnContainer,
                                fg = sem.onWarnContainer
                            )
                        }
                    }
                }
            }

            if (loading) {
                LynxProgressCard(
                    title = L("Memuat pratinjau berkas…", "Loading file preview…"),
                    subtitle = entry.name,
                    progress = null
                )
            } else {
                Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = preview,
                        color = cs.onSurfaceVariant,
                        fontSize = 10.6.sp,
                        lineHeight = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}

// ============================================================
//  OVERLAY D: PER-APP ART COMPILER MANAGER
// ============================================================

@Composable
private fun ArtCompilerOverlay(
    scan: ArtScanResult?,
    isScanning: Boolean,
    scanProgress: ArtScanProgress?,
    isCompiling: Boolean,
    isPullRefreshing: Boolean,
    pullRefreshEnabled: Boolean,
    onPullRefresh: () -> Unit,
    progress: ArtCompileProgress?,
    selectedProfile: String,
    onProfileChange: (String) -> Unit,
    selectedTab: String,
    onTabChange: (String) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onTogglePackage: (String, Boolean) -> Unit,
    onSelectAllVisible: (Set<String>, Boolean) -> Unit,
    onOpenDetail: (ArtPackageEntry) -> Unit,
    onStartCompile: () -> Unit,
    onStopCompile: () -> Unit,
    onDismiss: () -> Unit,
    en: Boolean,
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val q = query.trim().lowercase(Locale.ROOT)
    val allPackages = scan?.packages.orEmpty()

    val filtered = remember(allPackages, selectedTab, q) {
        allPackages.filter { pkg ->
            when (selectedTab) {
                "user" -> if (pkg.isSystem) return@filter false
                "system" -> if (!pkg.isSystem) return@filter false
                "unopt" -> if (!pkg.isUnoptimized) return@filter false
            }
            q.isEmpty() ||
                pkg.appName.lowercase(Locale.ROOT).contains(q) ||
                pkg.packageName.lowercase(Locale.ROOT).contains(q)
        }
    }

    val selectedPkgs = allPackages.filter { it.selected }
    val allVisibleChecked = filtered.isNotEmpty() && filtered.all { it.selected }
    val lowBattery = (scan?.batteryPct ?: 100) in 0..24
    val heavyMode = selectedProfile == "speed" || selectedProfile == "everything"
    val lowStorage = heavyMode && (scan?.dataFreeGb ?: 100f) in 0f..5f

    val profileMeta = when (selectedProfile) {
        "speed-profile" -> L("Seimbang (disarankan)", "Balanced (recommended)") to L("Optimasi jalur kode yang sering dipakai.", "Optimizes frequently used code paths.")
        "speed" -> L("Penuh", "Full") to L("Kompilasi seluruh metode — ukuran penyimpanan naik signifikan.", "Compiles all methods — significantly larger storage usage.")
        "space-profile" -> L("Hemat ruang", "Space saver") to L("Ringkas profil kode dengan penggunaan ruang rendah.", "Compact profiled compile for tight storage.")
        "verify" -> L("Minimal", "Minimal") to L("Hanya verifikasi dasar; paling hemat ruang.", "Basic verification only; lowest storage usage.")
        "everything" -> L("Semua kode", "Everything") to L("Kompilasi penuh termasuk kode jarang — lambat & besar.", "Compiles everything — slowest and largest.")
        else -> L("Reset bawaan", "Reset default") to L("Menghapus hasil kompilasi agar diatur ulang Android.", "Clears compiled data back to Android default.")
    }

    LynxFullScreenOverlay(
        title = L("Kompilasi aplikasi (ART)", "App compilation (ART)"),
        subtitle = L("Mode: ${artModeLabel(selectedProfile, en)}", "Mode: ${artModeLabel(selectedProfile, en)}"),
        onDismiss = onDismiss,
        scrollableBody = false,
        actions = {
            IconButton(
                onClick = onRefresh,
                enabled = !isScanning && !isCompiling,
                modifier = Modifier.size(44.dp)
            ) {
                MaintRefreshIcon(
                    isSpinning = isScanning,
                    contentDescription = L("Pindai ulang", "Rescan"),
                    tint = if (isScanning) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        bottomBar = {
            if (isCompiling) {
                Button(
                    onClick = onStopCompile,
                    colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Berhenti", "Stop"), fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = settingsControlTrackColor(),
                            contentColor = cs.onSurface
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(0.42f).defaultMinSize(minHeight = 46.dp)
                    ) {
                        Text(L("Tutup", "Close"), fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onStartCompile,
                        enabled = selectedPkgs.isNotEmpty() && !lowBattery && !isScanning,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(0.58f).defaultMinSize(minHeight = 46.dp)
                    ) {
                        Text(
                            text = when {
                                lowBattery -> L("Baterai < 25%", "Battery < 25%")
                                selectedProfile == "reset" -> L("Reset (${selectedPkgs.size})", "Reset (${selectedPkgs.size})")
                                else -> L("Kompilasi (${selectedPkgs.size})", "Compile (${selectedPkgs.size})")
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LynxIndeterminateStrip(visible = isScanning || isCompiling)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                // 6 human-labeled profile chips with pager swipe guard
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .guardParentPagerSwipe()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SystemMaintenanceToolsRepository.ALLOWED_ART_PROFILES.forEach { pk ->
                        val active = selectedProfile == pk
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) cs.primaryContainer else settingsControlTrackColor(),
                            border = if (active) BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)) else null,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isCompiling) { onProfileChange(pk) }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = artModeLabel(pk, en),
                                    color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                    fontSize = 11.4.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "${profileMeta.first} · ${profileMeta.second}",
                    color = cs.onSurfaceVariant,
                    fontSize = 11.2.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )

                if (lowBattery || lowStorage) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = sem.warnContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = sem.onWarnContainer, modifier = Modifier.size(16.dp))
                            val warnMsg = buildString {
                                if (lowBattery) append(L("Baterai ${scan?.batteryPct}% (< 25%) — isi daya dulu sebelum kompilasi.", "Battery ${scan?.batteryPct}% (< 25%) — charge before compiling."))
                                if (lowBattery && lowStorage) append(" ")
                                if (lowStorage) append(L("Ruang penyimpanan menipis (${String.format(Locale.US, "%.1f", scan?.dataFreeGb ?: 0f)} GB < 5 GB) untuk mode kompilasi penuh.", "Low storage space (${String.format(Locale.US, "%.1f", scan?.dataFreeGb ?: 0f)} GB < 5 GB) for full compilation."))
                            }
                            Text(warnMsg, color = sem.onWarnContainer, fontSize = 11.sp, lineHeight = 14.5.sp)
                        }
                    }
                }

                if (isCompiling && progress != null) {
                    val determinateProgress = if (progress.completedCount > 0 && progress.total > 0) {
                        (progress.completedCount.toFloat() / progress.total).coerceIn(0f, 1f)
                    } else null
                    LynxProgressCard(
                        title = "${progress.currentIndex}/${progress.total} · ${progress.currentAppName.ifBlank { L("Menyiapkan…", "Preparing…") }}",
                        subtitle = L(
                            "Berhasil: ${progress.succeeded} · Gagal: ${progress.failed}",
                            "Succeeded: ${progress.succeeded} · Failed: ${progress.failed}"
                        ),
                        progress = determinateProgress,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                MaintSearchBox(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = L("Cari aplikasi atau paket…", "Search app or package…"),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).guardParentPagerSwipe().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf(
                            "all" to L("Semua", "All"),
                            "user" to L("Pengguna", "User"),
                            "system" to L("Sistem", "System"),
                            "unopt" to L("Belum optimal", "Unopt")
                        ).forEach { (key, lbl) ->
                            MaintPillToggle(label = lbl, active = selectedTab == key, onClick = { onTabChange(key) })
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = filtered.isNotEmpty() && !isCompiling && !isScanning) {
                                onSelectAllVisible(filtered.map { it.packageName }.toSet(), !allVisibleChecked)
                            }
                            .padding(start = 6.dp)
                    ) {
                        Checkbox(
                            checked = allVisibleChecked,
                            onCheckedChange = if (filtered.isNotEmpty() && !isCompiling && !isScanning) {
                                { onSelectAllVisible(filtered.map { it.packageName }.toSet(), it) }
                            } else null,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(L("Pilih semua", "Select all"), color = cs.onSurfaceVariant, fontSize = 11.2.sp, maxLines = 1)
                    }
                }

                when {
                    isScanning -> {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LynxProgressCard(
                                title = L("Memindai status aplikasi…", "Scanning app status…"),
                                subtitle = scanProgress?.phase ?: L("Membaca status optimasi semua aplikasi…", "Reading optimization status for installed apps…"),
                                progress = scanProgress?.fraction
                            )
                            LynxSkeletonList(rowCount = 6, showIcon = true)
                        }
                    }

                    scan?.error != null -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MaintErrorRetryCard(
                                message = scan.error,
                                retryLabel = L("Coba lagi", "Retry"),
                                onRetry = onRefresh
                            )
                        }
                    }

                    else -> {
                        LynxPullToRefreshBox(
                            isRefreshing = isPullRefreshing,
                            onRefresh = onPullRefresh,
                            enabled = pullRefreshEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = settingsSheetCardColor(),
                                border = if (LocalLynxThemeDark.current) null else BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f)),
                                modifier = Modifier.fillMaxSize()
                            ) {
                            if (filtered.isEmpty()) {
                                Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                    Text(L("Tidak ada aplikasi yang cocok.", "No matching apps."), color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)
                                ) {
                                    itemsIndexed(filtered, key = { _, item -> item.packageName }) { idx, item ->
                                        if (idx > 0) SettingsInsetDivider(startPadding = 48.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 54.dp)
                                                .padding(vertical = 3.dp, horizontal = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Checkbox(
                                                checked = item.selected,
                                                enabled = !isCompiling,
                                                onCheckedChange = { onTogglePackage(item.packageName, it) },
                                                colors = CheckboxDefaults.colors(checkedColor = cs.primary),
                                                modifier = Modifier.size(44.dp)
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable(enabled = !isCompiling) { onOpenDetail(item) }
                                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                                            ) {
                                                AppIconImage(
                                                    packageName = item.packageName,
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.appName,
                                                        color = cs.onSurface,
                                                        fontSize = 12.6.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val kindLbl = if (item.isSystem) L("Sistem", "System") else L("Pengguna", "User")
                                                    val szLbl = if (item.odexBytes > 0L) formatSizeMb(item.odexMb) else "—"
                                                    Text(
                                                        text = "$kindLbl · $szLbl",
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 10.4.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                MaintBadgePill(
                                                    label = artFilterLabel(item.compilerFilter, en),
                                                    bg = if (item.isUnoptimized) sem.warnContainer else sem.safeContainer,
                                                    fg = if (item.isUnoptimized) sem.onWarnContainer else sem.onSafeContainer,
                                                    mono = false
                                                )
                                                Icon(
                                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
                                                    modifier = Modifier.size(18.dp)
                                                )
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

// ============================================================
//  OVERLAY E: ART PACKAGE DETAIL
// ============================================================

@Composable
private fun ArtDetailOverlay(
    entry: ArtPackageEntry,
    activeProfile: String,
    batteryPct: Int,
    isCompiling: Boolean,
    activeAction: String?,
    onCompileSingle: (String) -> Unit,
    onBack: () -> Unit,
    en: Boolean,
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val lowBattery = batteryPct in 0..24
    val compileMode = if (activeProfile == "reset") "speed-profile" else activeProfile
    val isCompilingNow = isCompiling && activeAction == "compile"
    val isResettingNow = isCompiling && activeAction == "reset"

    LynxFullScreenOverlay(
        title = entry.appName,
        subtitle = "${entry.packageName} · ${entry.abi}",
        showBackArrow = true,
        onDismiss = { if (!isCompiling) onBack() },
        scrollableBody = true,
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onBack,
                    enabled = !isCompiling,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = settingsControlTrackColor(),
                        contentColor = cs.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.42f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Kembali", "Back"), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { onCompileSingle(compileMode) },
                    enabled = !isCompiling && !lowBattery,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.58f).defaultMinSize(minHeight = 46.dp)
                ) {
                    if (isCompilingNow) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L("Mengompilasi…", "Compiling…"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    } else {
                        Text(
                            L("Kompilasi: ${artModeLabel(compileMode, en)}", "Compile: ${artModeLabel(compileMode, en)}"),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimatedVisibility(
                visible = isCompiling,
                enter = fadeIn(tween(160)) + expandVertically(tween(180)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
            ) {
                LynxProgressCard(
                    title = if (isResettingNow) {
                        L("Mengembalikan ke setelan bawaan…", "Resetting to default…")
                    } else {
                        L("Mengompilasi aplikasi…", "Compiling app…")
                    },
                    subtitle = entry.appName,
                    progress = null
                )
            }

            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppIconImage(entry.packageName, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.appName, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(entry.packageName, color = cs.onSurfaceVariant, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                    SettingsInsetDivider(fullWidth = true)
                    MaintKvRow(
                        L("Jenis & ABI", "Type & ABI"),
                        "${if (entry.isSystem) L("Sistem", "System") else L("Pengguna", "User")} · ${entry.abi}"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(L("Status saat ini", "Current status"), color = cs.onSurfaceVariant, fontSize = 12.sp)
                        MaintBadgePill(
                            label = artFilterLabel(entry.compilerFilter, en),
                            bg = if (entry.isUnoptimized) sem.warnContainer else sem.safeContainer,
                            fg = if (entry.isUnoptimized) sem.onWarnContainer else sem.onSafeContainer,
                            mono = false
                        )
                    }
                    MaintKvRow(L("Pemicu terakhir", "Last reason"), artReasonLabel(entry.reason, en), mono = false)
                    MaintKvRow(
                        L("Ukuran berkas optimasi", "Optimization data size"),
                        if (entry.odexBytes > 0L) formatSizeMb(entry.odexMb) else "—",
                        mono = true
                    )
                }
            }

            if (lowBattery) {
                Surface(shape = RoundedCornerShape(12.dp), color = sem.warnContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        L("Baterai di bawah 25% — hubungkan pengisi daya untuk mengompilasi.", "Battery below 25% — connect a charger to compile."),
                        color = sem.onWarnContainer,
                        fontSize = 11.4.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            FilledTonalButton(
                onClick = { onCompileSingle("reset") },
                enabled = !isCompiling && !lowBattery,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = settingsControlTrackColor(),
                    contentColor = cs.onSurface
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp)
            ) {
                if (isResettingNow) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(L("Mereset…", "Resetting…"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                } else {
                    Text(L("Reset ke bawaan", "Reset to default"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ============================================================
//  SHARED UI PRIMITIVES
// ============================================================

@Composable
private fun MaintStatTile(
    label: String,
    value: String,
    sub: String,
    progress: Float,
    isLoading: Boolean,
    loadingLabel: String,
    valueColor: Color,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = settingsControlTrackColor(),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 10.4.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = if (isLoading) loadingLabel else value,
                color = if (isLoading) cs.onSurfaceVariant else valueColor,
                fontSize = if (isLoading) 12.2.sp else 14.5.sp,
                fontWeight = if (isLoading) FontWeight.Medium else FontWeight.Bold,
                fontFamily = if (isLoading) FontFamily.Default else FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isLoading) " " else sub,
                color = cs.onSurfaceVariant.copy(alpha = 0.8f),
                fontSize = 9.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = barColor,
                    trackColor = cs.outlineVariant.copy(alpha = 0.35f),
                    strokeCap = StrokeCap.Round
                )
            } else {
                LynxSmoothProgressBar(
                    progress = progress,
                    color = barColor,
                    trackColor = cs.outlineVariant.copy(alpha = 0.35f),
                    height = 4.dp
                )
            }
        }
    }
}

@Composable
private fun MaintActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    buttonLabel: String,
    isBusy: Boolean,
    isPrimaryTonal: Boolean,
    onClick: () -> Unit,
    buttonEnabled: Boolean = !isBusy
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(21.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = cs.onSurface, fontSize = 13.7.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.3.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        FilledTonalButton(
            onClick = onClick,
            enabled = buttonEnabled,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (isPrimaryTonal) cs.primaryContainer else settingsControlTrackColor(),
                contentColor = if (isPrimaryTonal) cs.onPrimaryContainer else cs.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
        ) {
            if (isBusy && !buttonEnabled) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp), color = cs.onSurfaceVariant)
            } else if (isBusy) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(13.dp), color = cs.primary)
                Spacer(Modifier.width(6.dp))
                Text(buttonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            } else {
                Text(buttonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MaintErrorRetryCard(
    message: String,
    retryLabel: String,
    onRetry: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = sem.warn,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = message,
                color = cs.onSurface,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            FilledTonalButton(
                onClick = onRetry,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 42.dp)
            ) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(retryLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MaintSegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = if (selected) cs.primaryContainer else Color.Transparent,
        modifier = modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                fontSize = 11.8.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MaintPillToggle(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) cs.primaryContainer else settingsControlTrackColor(),
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                fontSize = 10.6.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MaintBadgePill(
    label: String,
    bg: Color,
    fg: Color,
    mono: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 9.4.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MaintRefreshIcon(
    isSpinning: Boolean,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val angle = if (isSpinning) {
        val inf = rememberInfiniteTransition(label = "maint_overlay_refresh_spin")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "maint_overlay_refresh_angle"
        ).value
    } else 0f
    Icon(
        imageVector = Icons.Rounded.Refresh,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.rotate(angle)
    )
}

@Composable
private fun MaintSearchBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val en = AppLocale.isEnglish(LocalContext.current)
    LynxCompactSearchBar(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier,
        clearContentDescription = if (en) "Clear" else "Bersihkan",
        containerColor = settingsControlTrackColor(),
        accentColor = cs.primary
    )
}

@Composable
private fun MaintKvRow(label: String, value: String, mono: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 12.sp)
        Text(
            text = value,
            color = cs.onSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun artModeLabel(profile: String, en: Boolean): String = when (profile) {
    "speed-profile" -> if (en) "Balanced" else "Seimbang"
    "speed" -> if (en) "Full" else "Penuh"
    "space-profile" -> if (en) "Space saver" else "Hemat ruang"
    "verify" -> if (en) "Minimal" else "Minimal"
    "everything" -> if (en) "Everything" else "Semua kode"
    "reset" -> if (en) "Reset" else "Reset"
    else -> if (en) "Balanced" else "Seimbang"
}

private fun artFilterLabel(filter: String, en: Boolean): String = when (filter.lowercase(Locale.ROOT)) {
    "speed-profile" -> if (en) "Balanced" else "Seimbang"
    "speed" -> if (en) "Full" else "Penuh"
    "space-profile" -> if (en) "Space saver" else "Hemat ruang"
    "space" -> if (en) "Compact" else "Ringkas"
    "verify" -> if (en) "Minimal" else "Minimal"
    "quicken" -> if (en) "Quick" else "Cepat"
    "assume-verified" -> if (en) "Basic" else "Dasar"
    "extract" -> if (en) "Extracted" else "Terekstrak"
    "run-from-apk" -> if (en) "Not compiled" else "Belum dikompilasi"
    "everything" -> if (en) "Everything" else "Semua kode"
    "everything-profile" -> if (en) "All used" else "Semua terpakai"
    "reset" -> if (en) "Reset" else "Reset"
    "unknown", "" -> if (en) "Unknown" else "Tidak diketahui"
    else -> filter.replace('-', ' ').replaceFirstChar { it.uppercase(Locale.US) }
}

private fun artReasonLabel(reason: String, en: Boolean): String = when (reason.lowercase(Locale.ROOT)) {
    "install", "first-boot" -> if (en) "First install" else "Instalasi awal"
    "install-fast" -> if (en) "Fast install" else "Instalasi cepat"
    "install-bulk", "install-bulk-secondary", "install-bulk-downgraded", "install-bulk-secondary-downgraded" ->
        if (en) "Bulk install" else "Instalasi massal"
    "install-dm" -> if (en) "Store profile" else "Profil toko"
    "bg-dexopt", "background" -> if (en) "Background" else "Latar belakang"
    "cmdline" -> if (en) "Manual" else "Manual"
    "boot-after-ota", "ota" -> if (en) "System update" else "Pembaruan sistem"
    "boot-after-mainline-update" -> if (en) "Module update" else "Pembaruan modul"
    "inactive" -> if (en) "Inactive app" else "Aplikasi jarang dipakai"
    "shared" -> if (en) "Shared app" else "Aplikasi bersama"
    "vdex", "vdex-dm" -> if (en) "Verified cache" else "Cache terverifikasi"
    "unknown", "" -> if (en) "Unknown" else "Tidak diketahui"
    else -> reason.replace('-', ' ').replaceFirstChar { it.uppercase(Locale.US) }
}

private fun userProfileLabel(userId: Int, en: Boolean): String =
    if (userId == 0) {
        if (en) "Primary profile" else "Profil utama"
    } else {
        if (en) "Profile $userId" else "Profil $userId"
    }

private fun formatAgeDays(days: Int, en: Boolean): String = when {
    days <= 0 -> if (en) "Today" else "Hari ini"
    days == 1 -> if (en) "1d" else "1 hari"
    else -> if (en) "${days}d" else "$days hari"
}

private fun formatSizeMb(mb: Float): String = when {
    mb >= 1024f -> String.format(Locale.US, "%.2f GB", mb / 1024f)
    mb >= 10f -> String.format(Locale.US, "%.0f MB", mb)
    mb >= 0.1f -> String.format(Locale.US, "%.1f MB", mb)
    mb > 0f -> "< 0.1 MB"
    else -> "0 MB"
}

private suspend fun readSwapCapacityGb(): SwapCapacityGb = withContext(Dispatchers.IO) {
    var totalKb = -1L
    var freeKb = -1L
    runCatching {
        val num = Regex("""(\d+)""")
        File("/proc/meminfo").useLines { seq ->
            for (line in seq) {
                when {
                    line.startsWith("SwapTotal:") -> totalKb = num.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                    line.startsWith("SwapFree:") -> freeKb = num.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                }
            }
        }
    }
    if (totalKb > 0L && freeKb >= 0L) {
        val div = 1024f * 1024f
        SwapCapacityGb(
            usedGb = ((totalKb - freeKb).coerceAtLeast(0L) / div),
            totalGb = (totalKb / div)
        )
    } else SwapCapacityGb()
}
