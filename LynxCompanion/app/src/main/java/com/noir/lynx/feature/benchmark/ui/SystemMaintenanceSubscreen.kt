package com.noir.lynx.feature.benchmark.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.BenchmarkResourceSummary
import com.noir.lynx.data.LynxBenchmarkRepository
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.AppCacheDetail
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.ArtCompileProgress
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.ArtPackageEntry
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.ArtScanResult
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempAppCacheEntry
import com.noir.lynx.feature.benchmark.data.SystemMaintenanceToolsRepository.TempOtherFileEntry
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
 * SystemMaintenanceSubscreen v2 — Dedicated maintenance hub with live capacity bars,
 * persisted last-run timestamps, honest kernel maintenance actions, Precision Temp Cleaner,
 * and Per-APK ART Compiler Manager.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemMaintenanceSubscreen(
    viewModel: LynxViewModel,
    onBack: () -> Unit,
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

    var summary by remember { mutableStateOf(BenchmarkResourceSummary()) }
    var swapCap by remember { mutableStateOf(SwapCapacityGb()) }
    val busyMap = remember { mutableStateMapOf<String, Boolean>() }
    val lastRunMap = remember {
        mutableStateMapOf<String, String>().apply {
            putAll(SystemMaintenanceToolsRepository.getLastRunMap(context))
        }
    }
    var confirmSpec by remember { mutableStateOf<MaintConfirm?>(null) }
    var activeOverlay by remember { mutableStateOf<MaintOverlay>(MaintOverlay.None) }

    // Precision Temp Cleaner state
    var isScanningTemp by remember { mutableStateOf(false) }
    var isCleaningTemp by remember { mutableStateOf(false) }
    var tempScan by remember { mutableStateOf<TempScanResult?>(null) }
    var tempTab by remember { mutableIntStateOf(0) } // 0=apps, 1=files
    var tempQuery by remember { mutableStateOf("") }
    var tempMinMb by remember { mutableIntStateOf(1) }
    var tempAgeFilter by remember { mutableStateOf("all") } // all | 7 | 30

    // ART Compiler Manager state
    var isScanningArt by remember { mutableStateOf(false) }
    var artScan by remember { mutableStateOf<ArtScanResult?>(null) }
    var artProfile by remember { mutableStateOf("speed-profile") }
    var artTab by remember { mutableStateOf("all") } // all | user | system | unopt
    var artQuery by remember { mutableStateOf("") }
    var isCompilingArt by remember { mutableStateOf(false) }
    var artProgress by remember { mutableStateOf<ArtCompileProgress?>(null) }
    val artCancelFlag = remember { AtomicBoolean(false) }

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    fun refreshSummary() {
        scope.launch {
            summary = LynxBenchmarkRepository.readResourceSummary()
            swapCap = readSwapCapacityGb()
        }
    }

    fun refreshTempScan() {
        if (isScanningTemp) return
        isScanningTemp = true
        scope.launch {
            tempScan = SystemMaintenanceToolsRepository.scanTempTargets(context)
            isScanningTemp = false
        }
    }

    fun refreshArtScan() {
        if (isScanningArt || isCompilingArt) return
        isScanningArt = true
        scope.launch {
            artScan = SystemMaintenanceToolsRepository.scanArtPackages(context)
            isScanningArt = false
        }
    }

    fun runAction(action: String) {
        if (busyMap[action] == true) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        busyMap[action] = true
        scope.launch {
            val (ok, msg) = LynxRepository.executeQuickMaintenance(action)
            busyMap[action] = false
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

    val cleanableMb = remember(tempScan) {
        val scan = tempScan ?: return@remember 0f
        val appBytes = scan.appCaches.filter { !it.isRunning && !it.isWhitelisted }.sumOf { it.cleanableBytes }
        val fileBytes = scan.otherFiles.filter { it.group != "/data/local/tmp" }.sumOf { it.sizeBytes }
        (appBytes + fileBytes) / (1024f * 1024f)
    }

    val unoptArtCount = remember(artScan) { artScan?.packages?.count { it.isUnoptimized } ?: 0 }
    val totalArtCount = artScan?.packages?.size ?: 0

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
            actions = {
                IconButton(
                    onClick = {
                        refreshSummary()
                        if (tempScan != null && !isScanningTemp) refreshTempScan()
                        if (artScan != null && !isScanningArt && !isCompilingArt) refreshArtScan()
                        Toast.makeText(context, L("Kondisi perangkat diperbarui", "Device status refreshed"), Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, L("Segarkan", "Refresh"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        )
        HorizontalDivider(
            color = if (isScrolled) cs.outlineVariant.copy(alpha = 0.42f) else Color.Transparent,
            thickness = 0.6.dp
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // ── Kondisi perangkat ──
            item(key = "res_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = L("Kondisi perangkat", "Device status"),
                            color = cs.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val ramFreeGb = if (summary.memAvailableMb >= 0L) summary.memAvailableMb / 1024f else -1f
                            val ramTotalGb = if (summary.memTotalMb > 0L) summary.memTotalMb / 1024f else -1f
                            val ramUsedFrac = if (ramFreeGb >= 0f && ramTotalGb > 0f) {
                                ((ramTotalGb - ramFreeGb) / ramTotalGb).coerceIn(0f, 1f)
                            } else 0f

                            val swapPct = summary.swapUsedPct.coerceAtLeast(0)
                            val swapSub = if (swapCap.totalGb > 0f && swapCap.usedGb >= 0f) {
                                String.format(Locale.US, "%.1f / %.1f GB", swapCap.usedGb, swapCap.totalGb)
                            } else L("Terpakai", "Used")

                            val dataLow = summary.dataFreeGb in 0f..5f
                            val dataUsedFrac = if (summary.dataFreeGb >= 0f && summary.dataTotalGb > 0f) {
                                ((summary.dataTotalGb - summary.dataFreeGb) / summary.dataTotalGb).coerceIn(0f, 1f)
                            } else 0f

                            MaintStatTile(
                                label = L("RAM bebas", "Free RAM"),
                                value = if (ramFreeGb >= 0f) String.format(Locale.US, "%.1f GB", ramFreeGb) else "—",
                                sub = if (ramTotalGb > 0f) L("dari ${String.format(Locale.US, "%.0f", ramTotalGb)} GB", "of ${String.format(Locale.US, "%.0f", ramTotalGb)} GB") else L("Tersedia", "Available"),
                                progress = ramUsedFrac,
                                valueColor = cs.onSurface,
                                barColor = cs.primary,
                                modifier = Modifier.weight(1f)
                            )
                            MaintStatTile(
                                label = "Swap",
                                value = if (summary.swapUsedPct >= 0) "$swapPct%" else "—",
                                sub = swapSub,
                                progress = if (summary.swapUsedPct >= 0) (swapPct / 100f).coerceIn(0f, 1f) else 0f,
                                valueColor = cs.onSurface,
                                barColor = cs.primary,
                                modifier = Modifier.weight(1f)
                            )
                            MaintStatTile(
                                label = "/data",
                                value = if (summary.dataFreeGb >= 0f) String.format(Locale.US, "%.0f GB", summary.dataFreeGb) else "—",
                                sub = if (summary.dataTotalGb > 0f) L("dari ${String.format(Locale.US, "%.0f", summary.dataTotalGb)} GB", "of ${String.format(Locale.US, "%.0f", summary.dataTotalGb)} GB") else L("Kosong", "Free"),
                                progress = dataUsedFrac,
                                valueColor = if (dataLow) sem.warn else sem.safe,
                                barColor = if (dataLow) sem.warn else cs.primary,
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
                        subtitle = L("FSTRIM pada partisi /data", "FSTRIM on /data partition") + lastLabel("fstrim"),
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
                        subtitle = L("Kompaksi RAM & pagecache sementara", "RAM compaction & pagecache") + lastLabel("clean_memory_and_cache"),
                        buttonLabel = L("Rapikan", "Clean"),
                        isBusy = busyMap["clean_memory_and_cache"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "clean_memory_and_cache",
                                title = L("Rapikan memori?", "Clean memory?"),
                                body = L(
                                    "Menjalankan kompaksi RAM dan membersihkan pagecache sementara. Cache grafis & shader game tetap disimpan.",
                                    "Runs RAM compaction and clears temporary pagecache. Game graphics and shader caches are kept."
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
                            isScanningTemp -> L("Memindai cache & berkas sementara...", "Scanning caches & temp files...")
                            tempScan?.error != null -> tempScan?.error.orEmpty()
                            tempScan == null -> L("Ketuk Tinjau untuk memindai", "Tap Review to scan")
                            cleanableMb >= 0.1f -> L(
                                "±${formatSizeMb(cleanableMb)} aman dibersihkan",
                                "~${formatSizeMb(cleanableMb)} safe to remove"
                            ) + lastLabel("temp")
                            else -> L("Tidak ada berkas sementara", "No temporary files") + lastLabel("temp")
                        },
                        buttonLabel = L("Tinjau", "Review"),
                        isBusy = isScanningTemp || isCleaningTemp,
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
                            isScanningArt -> L("Memindai status kompilasi paket...", "Scanning package compilation state...")
                            artScan?.error != null -> artScan?.error.orEmpty()
                            artScan == null -> L("Ketuk Kelola untuk memindai", "Tap Manage to scan")
                            else -> L(
                                "$unoptArtCount belum optimal · $totalArtCount paket",
                                "$unoptArtCount unoptimized · $totalArtCount apps"
                            ) + lastLabel("dexopt")
                        },
                        buttonLabel = L("Kelola", "Manage"),
                        isBusy = isScanningArt || isCompilingArt,
                        isPrimaryTonal = false,
                        onClick = {
                            activeOverlay = MaintOverlay.ArtManager
                            if (artScan == null && !isScanningArt) refreshArtScan()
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
                        subtitle = L("Pulihkan audioserver saat suara macet", "Recover audioserver if audio stalls") + lastLabel("restart_audioserver"),
                        buttonLabel = L("Ulang", "Restart"),
                        isBusy = busyMap["restart_audioserver"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "restart_audioserver",
                                title = L("Mulai ulang layanan audio?", "Restart audio service?"),
                                body = L(
                                    "Suara yang sedang diputar akan terhenti sebentar lalu tersambung kembali.",
                                    "Playing audio pauses briefly while audioserver restarts."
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
                        subtitle = L("Pulihkan layanan video & codec", "Recover video & codec services") + lastLabel("restart_media"),
                        buttonLabel = L("Ulang", "Restart"),
                        isBusy = busyMap["restart_media"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "restart_media",
                                title = L("Mulai ulang layanan media?", "Restart media services?"),
                                body = L(
                                    "Pemutaran video dan kamera yang aktif akan dihentikan sementara saat mediaserver, media.extractor & media.codec dimulai ulang.",
                                    "Active video playback and camera streams pause briefly while mediaserver, media.extractor & media.codec restart."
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
                        title = L("Kosongkan buffer log", "Flush log buffers"),
                        subtitle = L("Bersihkan dmesg & logcat saat ini", "Clear current dmesg & logcat") + lastLabel("flush_logs"),
                        buttonLabel = L("Kosongkan", "Flush"),
                        isBusy = busyMap["flush_logs"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "flush_logs",
                                title = L("Kosongkan buffer log?", "Flush log buffers?"),
                                body = L(
                                    "Riwayat dmesg dan logcat saat ini akan dihapus.",
                                    "Current dmesg and logcat buffers will be cleared."
                                ),
                                hint = L(
                                    "Saran: ekspor paket diagnostik (.zip) dulu melalui Pengaturan → Ekspor paket diagnostik jika Anda sedang menyelidiki masalah.",
                                    "Tip: export a diagnostic archive (.zip) first via Settings → Export diagnostic package if you are investigating an issue."
                                ),
                                confirmLabel = L("Kosongkan", "Flush"),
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
                        subtitle = L("Pulihkan CPU, GPU, thermal & I/O", "Restore CPU, GPU, thermal & I/O") + lastLabel("reset_to_stock"),
                        buttonLabel = L("Reset", "Reset"),
                        isBusy = busyMap["reset_to_stock"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "reset_to_stock",
                                title = L("Reset parameter kernel?", "Reset kernel parameters?"),
                                body = L(
                                    "Parameter CPU, GPU, thermal, dan I/O yang dikelola Lynx dikembalikan ke bawaan perangkat. Skrip boot dan partisi sistem tidak diubah.",
                                    "CPU, GPU, thermal, and I/O parameters managed by Lynx revert to defaults. Boot scripts and partitions are untouched."
                                ),
                                confirmLabel = L("Reset", "Reset"),
                                isDestructive = false
                            )
                        }
                    )
                }
                Text(
                    text = L(
                        "Untuk meninjau riwayat crash atau mengekspor paket diagnostik (.zip), buka Alat → Pusat log & forensik atau Pengaturan → Ekspor paket diagnostik.",
                        "To inspect crash history or export diagnostic archives (.zip), open Tools → Logs & forensics or Settings → Export diagnostic package."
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
                isCleaning = isCleaningTemp,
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
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.cleanSelectedTargets(
                            context = context,
                            apps = targetApps,
                            files = targetFiles,
                            knownUserIds = current.userIds
                        )
                        isCleaningTemp = false
                        lastRunMap["temp"] = SystemMaintenanceToolsRepository.recordLastRun(context, "temp")
                        val freedMb = (if (res.freedBytesReported > 0L) res.freedBytesReported else res.statFsDeltaBytes) / (1024f * 1024f)
                        val skipTotal = res.skippedActiveApps + res.skippedWhitelistedApps
                        val msg = buildString {
                            append(L("Dibebaskan ${formatSizeMb(freedMb)}", "Freed ${formatSizeMb(freedMb)}"))
                            if (skipTotal > 0) append(L(" · $skipTotal app dilewati", " · $skipTotal skipped"))
                            if (res.errors.isNotEmpty()) append(L(" · ${res.errors.size} gagal", " · ${res.errors.size} failed"))
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        refreshSummary()
                        refreshTempScan()
                    }
                },
                onDismiss = { if (!isCleaningTemp) activeOverlay = MaintOverlay.None },
                L = ::L
            )
        }

        is MaintOverlay.AppCacheDetailView -> {
            val latestEntry = tempScan?.appCaches?.firstOrNull { it.id == ov.entry.id } ?: ov.entry
            AppCacheDetailOverlay(
                entry = latestEntry,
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
                        Toast.makeText(context, L("Tidak dapat membuka Info app.", "Unable to open App info."), Toast.LENGTH_SHORT).show()
                    }
                },
                onCleanSingle = {
                    val current = tempScan ?: return@AppCacheDetailOverlay
                    isCleaningTemp = true
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.cleanSelectedTargets(
                            context = context,
                            apps = listOf(latestEntry),
                            files = emptyList(),
                            knownUserIds = current.userIds
                        )
                        isCleaningTemp = false
                        lastRunMap["temp"] = SystemMaintenanceToolsRepository.recordLastRun(context, "temp")
                        val freedMb = res.freedBytesReported / (1024f * 1024f)
                        Toast.makeText(
                            context,
                            if (res.skippedActiveApps > 0) L("${latestEntry.appName} sedang aktif, dilewati.", "${latestEntry.appName} is active, skipped.")
                            else if (res.skippedWhitelistedApps > 0) L("${latestEntry.appName} masuk daftar lewati.", "${latestEntry.appName} is whitelisted.")
                            else L("Cache ${latestEntry.appName} dihapus (${formatSizeMb(freedMb)})", "Cleared ${latestEntry.appName} cache (${formatSizeMb(freedMb)})"),
                            Toast.LENGTH_LONG
                        ).show()
                        refreshSummary()
                        refreshTempScan()
                        activeOverlay = MaintOverlay.TempCleaner
                    }
                },
                onBack = { activeOverlay = MaintOverlay.TempCleaner },
                L = ::L
            )
        }

        is MaintOverlay.FilePreviewView -> {
            FilePreviewOverlay(
                entry = ov.entry,
                userIds = tempScan?.userIds ?: listOf(0),
                isDeleting = isCleaningTemp,
                onDeleteSingle = {
                    val current = tempScan ?: return@FilePreviewOverlay
                    isCleaningTemp = true
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.cleanSelectedTargets(
                            context = context,
                            apps = emptyList(),
                            files = listOf(ov.entry),
                            knownUserIds = current.userIds
                        )
                        isCleaningTemp = false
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
                onBack = { activeOverlay = MaintOverlay.TempCleaner },
                L = ::L
            )
        }

        MaintOverlay.ArtManager -> {
            ArtCompilerOverlay(
                scan = artScan,
                isScanning = isScanningArt,
                isCompiling = isCompilingArt,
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
                    artProgress = ArtCompileProgress(0, targets.size, "", "", 0, 0)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.compilePackages(
                            packages = targets,
                            profile = artProfile,
                            onProgress = { p -> artProgress = p },
                            isCancelled = { artCancelFlag.get() }
                        )
                        isCompilingArt = false
                        artProgress = null
                        if (res.succeeded > 0) {
                            lastRunMap["dexopt"] = SystemMaintenanceToolsRepository.recordLastRun(context, "dexopt")
                        }
                        val msg = when {
                            res.cancelled -> L(
                                "Kompilasi dihentikan (${res.succeeded}/${res.totalTargeted} selesai)",
                                "Compilation stopped (${res.succeeded}/${res.totalTargeted} done)"
                            )
                            res.failed > 0 -> L(
                                "${res.succeeded} berhasil, ${res.failed} gagal (${res.profile})",
                                "${res.succeeded} succeeded, ${res.failed} failed (${res.profile})"
                            )
                            else -> L(
                                "${res.succeeded} aplikasi dikompilasi (${res.profile})",
                                "${res.succeeded} apps compiled (${res.profile})"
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
                onCompileSingle = { mode ->
                    if (isCompilingArt) return@ArtDetailOverlay
                    artCancelFlag.set(false)
                    isCompilingArt = true
                    scope.launch {
                        val res = SystemMaintenanceToolsRepository.compilePackages(
                            packages = listOf(latest),
                            profile = mode,
                            onProgress = { },
                            isCancelled = { artCancelFlag.get() }
                        )
                        val refreshed = SystemMaintenanceToolsRepository.readSingleArtStatus(latest.packageName)
                        isCompilingArt = false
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
                        Toast.makeText(
                            context,
                            if (res.succeeded > 0) L("${latest.appName} → ${refreshed?.first ?: mode}", "${latest.appName} → ${refreshed?.first ?: mode}")
                            else res.errors.firstOrNull().orEmpty().ifBlank { L("Gagal mengompilasi aplikasi.", "Failed to compile app.") },
                            Toast.LENGTH_LONG
                        ).show()
                        refreshSummary()
                    }
                },
                onBack = { activeOverlay = MaintOverlay.ArtManager },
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
    isCleaning: Boolean,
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
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val allApps = scan?.appCaches.orEmpty()
    val allFiles = scan?.otherFiles.orEmpty()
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
                Icon(Icons.Rounded.Refresh, L("Pindai ulang", "Rescan"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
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
                        Text(L("Membersihkan...", "Cleaning..."), fontWeight = FontWeight.SemiBold, maxLines = 1)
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                        label = L("Cache aplikasi (${allApps.size})", "App cache (${allApps.size})"),
                        selected = isAppTab,
                        onClick = { onTabChange(0) },
                        modifier = Modifier.weight(1f)
                    )
                    MaintSegmentButton(
                        label = L("Berkas lain (${allFiles.size})", "Other files (${allFiles.size})"),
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
                    placeholder = L("Cari aplikasi...", "Search apps...")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = selectableApps.isNotEmpty() && !isCleaning) {
                                onSelectAllVisible(selectableApps.map { it.id }.toSet(), true, !allVisibleChecked)
                            }
                            .padding(end = 8.dp)
                    ) {
                        Checkbox(
                            checked = allVisibleChecked,
                            onCheckedChange = if (selectableApps.isNotEmpty() && !isCleaning) {
                                { onSelectAllVisible(selectableApps.map { it.id }.toSet(), true, it) }
                            } else null,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(L("Pilih semua", "Select all"), color = cs.onSurfaceVariant, fontSize = 12.sp)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("all" to L("Semua", "All"), "7" to "> 7 h", "30" to "> 30 h").forEach { (key, lbl) ->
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
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = visibleFiles.isNotEmpty() && !isCleaning) {
                                onSelectAllVisible(visibleFiles.map { it.id }.toSet(), false, !allVisibleChecked)
                            }
                            .padding(end = 4.dp)
                    ) {
                        Checkbox(
                            checked = allVisibleChecked,
                            onCheckedChange = if (visibleFiles.isNotEmpty() && !isCleaning) {
                                { onSelectAllVisible(visibleFiles.map { it.id }.toSet(), false, it) }
                            } else null,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(L("Pilih", "All"), color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                    }
                }
            }

            if (isScanning) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Text(L("Memindai cache multi-user & berkas sementara...", "Scanning multi-user caches & temp files..."), color = cs.onSurfaceVariant, fontSize = 12.2.sp)
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = settingsSheetCardColor(),
                    border = if (LocalLynxThemeDark.current) null else BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f)),
                    modifier = Modifier.weight(1f).fillMaxWidth()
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
                                                    append("${item.fileCount} ${L("berkas", "files")} · u${item.userId}")
                                                    if (item.shaderBytes > 0L) append(" · ${L("shader disimpan", "shader kept")}")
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
                                                    file.statusBadge?.let { badge ->
                                                        MaintBadgePill(
                                                            label = if (badge == "Sudah terpasang") L("Sudah terpasang", "Installed") else L("Hati-hati", "Caution"),
                                                            bg = sem.warnContainer,
                                                            fg = sem.onWarnContainer
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = "${file.group} · ${file.ageDays} ${L("hari", "d")}",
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

            Text(
                text = if (isAppTab) {
                    L(
                        "Login, database, Cookies WebView, dan shader vendor tidak dihapus.",
                        "Logins, databases, WebView cookies, and vendor shaders are kept."
                    )
                } else {
                    L(
                        "Berkas /data/local/tmp tidak dicentang otomatis. Ketuk baris untuk pratinjau aman sebelum menghapus.",
                        "/data/local/tmp files are unchecked by default. Tap a row to preview safely before deleting."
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

// ============================================================
//  OVERLAY B: DETAIL CACHE APP
// ============================================================

@Composable
private fun AppCacheDetailOverlay(
    entry: TempAppCacheEntry,
    isCleaning: Boolean,
    onToggleWhitelist: (Boolean) -> Unit,
    onOpenAppInfo: () -> Unit,
    onCleanSingle: () -> Unit,
    onBack: () -> Unit,
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    var detail by remember(entry.id) { mutableStateOf<AppCacheDetail?>(null) }
    var loading by remember(entry.id) { mutableStateOf(true) }

    LaunchedEffect(entry.id) {
        loading = true
        detail = SystemMaintenanceToolsRepository.inspectAppCache(entry.packageName, entry.userId)
        loading = false
    }

    LynxFullScreenOverlay(
        title = entry.appName,
        subtitle = "${entry.packageName} · u${entry.userId}",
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
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = settingsControlTrackColor(),
                        contentColor = cs.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.45f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Kembali", "Back"), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onCleanSingle,
                    enabled = !isCleaning && !entry.isRunning && !entry.isWhitelisted && entry.cleanableBytes > 0L,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.55f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(
                        L("Hapus (${formatSizeMb(entry.cleanableMb)})", "Clear (${formatSizeMb(entry.cleanableMb)})"),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppIconImage(entry.packageName, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.appName, color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${entry.packageName} · u${entry.userId}",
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
                            Text(L("Shader / kode grafis", "Shader / graphics"), color = cs.onSurfaceVariant, fontSize = 12.sp)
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
                        Text(L("Info app sistem", "System app info"), color = cs.primary, fontSize = 13.2.sp, fontWeight = FontWeight.SemiBold)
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

            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                when {
                    loading -> Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                    detail?.entries.isNullOrEmpty() -> Text(
                        L("Tidak ada subfolder yang dapat dirinci.", "No subfolders available to inspect."),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                    else -> Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
        preview = SystemMaintenanceToolsRepository.previewTempFile(entry.path, userIds)
        loading = false
    }

    LynxFullScreenOverlay(
        title = entry.name,
        subtitle = entry.group,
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
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = settingsControlTrackColor(),
                        contentColor = cs.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.45f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Kembali", "Back"), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onDeleteSingle,
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.55f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Text(L("Hapus berkas", "Delete file"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L("Lokasi", "Location"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                    Text(entry.path, color = cs.onSurface, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    SettingsInsetDivider(fullWidth = true)
                    MaintKvRow(
                        L("Ukuran · Umur", "Size · Age"),
                        "${formatSizeMb(entry.sizeMb)} · ${entry.ageDays} ${L("hari", "d")}"
                    )
                    entry.statusBadge?.let { badge ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Status", color = cs.onSurfaceVariant, fontSize = 12.sp)
                            MaintBadgePill(
                                label = if (badge == "Sudah terpasang") L("Sudah terpasang", "Installed") else L("Hati-hati", "Caution"),
                                bg = sem.warnContainer,
                                fg = sem.onWarnContainer
                            )
                        }
                    }
                }
            }

            Surface(shape = RoundedCornerShape(18.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                } else {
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
//  OVERLAY D: PER-APK ART COMPILER MANAGER
// ============================================================

@Composable
private fun ArtCompilerOverlay(
    scan: ArtScanResult?,
    isScanning: Boolean,
    isCompiling: Boolean,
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
        "speed" -> L("Kecepatan penuh", "Full speed") to L("Kompilasi seluruh metode — ukuran /data naik signifikan.", "Compiles all methods — significantly larger /data usage.")
        "space-profile" -> L("Hemat ruang", "Space saver") to L("Ringkas profil kode dengan penggunaan ruang rendah.", "Compact profiled compile for tight storage.")
        "verify" -> L("Minimal", "Minimal") to L("Hanya verifikasi bytecode; paling hemat ruang.", "Bytecode verification only; lowest disk usage.")
        "everything" -> L("Semua kode", "Everything") to L("Kompilasi penuh termasuk kode jarang — lambat & besar.", "Compiles everything — slowest and largest.")
        else -> L("Reset bawaan", "Reset default") to L("Menghapus hasil kompilasi agar diatur ulang Android.", "Clears compiled artifacts back to Android default.")
    }

    LynxFullScreenOverlay(
        title = L("Kompilasi aplikasi (ART)", "App compilation (ART)"),
        subtitle = if (selectedProfile == "reset") "cmd package compile --reset" else "cmd package compile -m $selectedProfile",
        onDismiss = onDismiss,
        scrollableBody = false,
        actions = {
            IconButton(
                onClick = onRefresh,
                enabled = !isScanning && !isCompiling,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(Icons.Rounded.Refresh, L("Pindai ulang", "Rescan"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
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
                            text = if (lowBattery) L("Baterai < 25%", "Battery < 25%")
                            else L("Kompilasi (${selectedPkgs.size})", "Compile (${selectedPkgs.size})"),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // 6 profile chips with pager swipe guard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .guardParentPagerSwipe()
                    .horizontalScroll(rememberScrollState()),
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
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = pk,
                                color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                fontSize = 11.2.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = FontFamily.Monospace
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
                modifier = Modifier.padding(horizontal = 2.dp)
            )

            if (lowBattery || lowStorage) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = sem.warnContainer,
                    modifier = Modifier.fillMaxWidth()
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
                            if (lowStorage) append(L("Ruang /data menipis (${String.format(Locale.US, "%.1f", scan?.dataFreeGb ?: 0f)} GB < 5 GB) untuk mode kompilasi penuh.", "Low /data space (${String.format(Locale.US, "%.1f", scan?.dataFreeGb ?: 0f)} GB < 5 GB) for full compilation."))
                        }
                        Text(warnMsg, color = sem.onWarnContainer, fontSize = 11.sp, lineHeight = 14.5.sp)
                    }
                }
            }

            if (isCompiling && progress != null) {
                val frac = if (progress.total > 0) (progress.currentIndex.toFloat() / progress.total).coerceIn(0f, 1f) else 0f
                val pct = (frac * 100f).toInt()
                Surface(shape = RoundedCornerShape(14.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${progress.currentIndex}/${progress.total} · ${progress.currentAppName.ifBlank { L("Menyiapkan...", "Preparing...") }}",
                                color = cs.onSurface,
                                fontSize = 11.6.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text("$pct%", color = cs.primary, fontSize = 11.6.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        }
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            L("Berhasil: ${progress.succeeded} · Gagal: ${progress.failed}", "Succeeded: ${progress.succeeded} · Failed: ${progress.failed}"),
                            color = cs.onSurfaceVariant,
                            fontSize = 10.6.sp
                        )
                    }
                }
            }

            MaintSearchBox(
                value = query,
                onValueChange = onQueryChange,
                placeholder = L("Cari APK atau paket...", "Search app or package...")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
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
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = filtered.isNotEmpty() && !isCompiling) {
                            onSelectAllVisible(filtered.map { it.packageName }.toSet(), !allVisibleChecked)
                        }
                        .padding(start = 6.dp)
                ) {
                    Checkbox(
                        checked = allVisibleChecked,
                        onCheckedChange = if (filtered.isNotEmpty() && !isCompiling) {
                            { onSelectAllVisible(filtered.map { it.packageName }.toSet(), it) }
                        } else null,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(L("Semua", "All"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                }
            }

            if (isScanning) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Text(L("Membaca status dexopt semua paket...", "Reading dexopt state for installed apps..."), color = cs.onSurfaceVariant, fontSize = 12.2.sp)
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = settingsSheetCardColor(),
                    border = if (LocalLynxThemeDark.current) null else BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f)),
                    modifier = Modifier.weight(1f).fillMaxWidth()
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
                                            val kindLbl = if (item.isSystem) L("Sistem", "Sys") else L("Pengguna", "User")
                                            val szLbl = if (item.odexBytes > 0L) formatSizeMb(item.odexMb) else "—"
                                            Text(
                                                text = "$kindLbl · ${item.abi} · $szLbl",
                                                color = cs.onSurfaceVariant,
                                                fontSize = 10.4.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        MaintBadgePill(
                                            label = item.compilerFilter,
                                            bg = if (item.isUnoptimized) sem.warnContainer else sem.safeContainer,
                                            fg = if (item.isUnoptimized) sem.onWarnContainer else sem.onSafeContainer,
                                            mono = true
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

// ============================================================
//  OVERLAY E: ART PACKAGE DETAIL
// ============================================================

@Composable
private fun ArtDetailOverlay(
    entry: ArtPackageEntry,
    activeProfile: String,
    batteryPct: Int,
    isCompiling: Boolean,
    onCompileSingle: (String) -> Unit,
    onBack: () -> Unit,
    L: (String, String) -> String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val lowBattery = batteryPct in 0..24
    val compileMode = if (activeProfile == "reset") "speed-profile" else activeProfile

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
                    if (isCompiling) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = cs.onPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L("Memproses...", "Working..."), fontWeight = FontWeight.SemiBold)
                    } else {
                        Text(
                            L("Kompilasi: $compileMode", "Compile: $compileMode"),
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
                        Text(L("Status saat ini", "Current filter"), color = cs.onSurfaceVariant, fontSize = 12.sp)
                        MaintBadgePill(
                            label = entry.compilerFilter,
                            bg = if (entry.isUnoptimized) sem.warnContainer else sem.safeContainer,
                            fg = if (entry.isUnoptimized) sem.onWarnContainer else sem.onSafeContainer,
                            mono = true
                        )
                    }
                    MaintKvRow(L("Pemicu terakhir", "Last reason"), entry.reason, mono = true)
                    MaintKvRow(
                        L("Ukuran odex / vdex", "odex / vdex size"),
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
                Text(L("Reset ke bawaan (--reset)", "Reset to default (--reset)"), fontWeight = FontWeight.SemiBold)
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
                value,
                color = valueColor,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(sub, color = cs.onSurfaceVariant.copy(alpha = 0.8f), fontSize = 9.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(cs.outlineVariant.copy(alpha = 0.35f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(barColor)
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
    onClick: () -> Unit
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
            enabled = !isBusy,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (isPrimaryTonal) cs.primaryContainer else settingsControlTrackColor(),
                contentColor = if (isPrimaryTonal) cs.onPrimaryContainer else cs.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
        ) {
            if (isBusy) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp), color = cs.onSurfaceVariant)
            } else {
                Text(buttonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
            .defaultMinSize(minHeight = 30.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
private fun MaintSearchBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = settingsControlTrackColor(),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(placeholder, color = cs.onSurfaceVariant.copy(alpha = 0.72f), fontSize = 12.8.sp, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(color = cs.onSurface, fontSize = 13.sp),
                    cursorBrush = SolidColor(cs.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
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
