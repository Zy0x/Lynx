package com.noir.lynx.feature.flasher.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.noir.lynx.core.cache.SystemProbeCache
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LocalLynxPagerSwipeGuard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxLivePulseDot
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.controls.rememberLynxPagerSwipeGuard
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxSnackbar
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.flasher.BackupIntegrityResult
import com.noir.lynx.feature.flasher.BackupIntegrityState
import com.noir.lynx.feature.flasher.DiscoveredFlashFile
import com.noir.lynx.feature.flasher.FlashEnvironmentStatus
import com.noir.lynx.feature.flasher.FlasherManager
import com.noir.lynx.feature.flasher.ImageValidationResult
import com.noir.lynx.feature.flasher.PartitionBlockInfo
import com.noir.lynx.feature.flasher.PartitionTarget
import com.noir.lynx.feature.flasher.SavedBootBackup
import com.noir.lynx.feature.flasher.SlotAndAvbStatus
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.resetKernelToStock
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private enum class HashCompareState { EMPTY, SHORT, MATCH, MISMATCH, UNAVAILABLE }
private enum class InstallStatusKind { READY, REVIEW, BLOCKED }
private enum class FlashLogLevel { INFO, OK, WARN, ERROR }
private data class FlashLogEntry(val level: FlashLogLevel, val text: String)

private fun parseFlashLogEntry(raw: String): FlashLogEntry {
    val trimmed = raw.trimStart()
    val level = when {
        trimmed.startsWith("[OK]") -> FlashLogLevel.OK
        trimmed.startsWith("[ERROR]") -> FlashLogLevel.ERROR
        trimmed.startsWith("[WARN]") -> FlashLogLevel.WARN
        else -> FlashLogLevel.INFO
    }
    return FlashLogEntry(level = level, text = raw)
}

/**
 * FlasherSubscreen — Pemasangan kernel (.zip / .img), cadangan partisi, dan reboot terarah.
 *
 * Parameter `onBack` bersifat opsional agar tetap kompatibel penuh dengan pemanggil lama di
 * ToolsTabContent (saat hosted di dalam LazyColumn maupun mode layar penuh mandiri).
 */
@Composable
fun FlasherSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val snackbarHostState = LocalLynxSnackbar.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id

    var selectedTab by remember { mutableIntStateOf(0) }
    var activeSlot by remember { mutableStateOf("") }
    var slotAvb by remember { mutableStateOf(SlotAndAvbStatus()) }
    val initialDataStats = remember {
        val bytes = SystemProbeCache.readDataStorageFreeBytes()
        val gb = if (bytes >= 0L) (bytes / (1024.0 * 1024.0 * 1024.0)).toFloat() else -1f
        bytes to gb
    }
    var envStatus by remember {
        mutableStateOf(
            FlashEnvironmentStatus(
                batteryPercent = uiState.batteryDetails?.level?.takeIf { it in 1..100 } ?: -1,
                dataFreeBytes = initialDataStats.first,
                dataFreeGb = initialDataStats.second
            )
        )
    }
    var partitions by remember { mutableStateOf<List<PartitionBlockInfo>>(emptyList()) }
    var discoveredFiles by remember { mutableStateOf<List<DiscoveredFlashFile>>(emptyList()) }
    var savedBackups by remember { mutableStateOf<List<SavedBootBackup>>(emptyList()) }
    var isLoadingData by remember { mutableStateOf(true) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    var partitionsExpanded by remember { mutableStateOf(false) }

    var selectedFile by remember { mutableStateOf<DiscoveredFlashFile?>(null) }
    var selectedTargetPartition by remember { mutableStateOf(PartitionTarget.BOOT) }
    var validationResult by remember { mutableStateOf<ImageValidationResult?>(null) }
    var isValidating by remember { mutableStateOf(false) }
    var hashCompareInput by remember { mutableStateOf("") }
    var extraChecksExpanded by remember { mutableStateOf(false) }

    var autoBackupEnabled by remember { mutableStateOf(true) }
    var isFlashing by remember { mutableStateOf(false) }
    var flashStepIndex by remember { mutableIntStateOf(0) }
    var flashStepLabel by remember { mutableStateOf("") }
    var terminalLogs by remember { mutableStateOf<List<FlashLogEntry>>(emptyList()) }
    var processLogExpanded by remember { mutableStateOf(true) }

    val integrityResults = remember { mutableStateMapOf<String, BackupIntegrityResult>() }
    val verifyingPaths = remember { mutableStateMapOf<String, Boolean>() }

    var showGuideSheet by remember { mutableStateOf(false) }
    var showTargetSheet by remember { mutableStateOf(false) }
    var showConfirmFlashDialog by remember { mutableStateOf(false) }
    var showPostFlashDialog by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showBackupAllDialog by remember { mutableStateOf(false) }
    var isBackingUpAll by remember { mutableStateOf(false) }
    var backupAllIndex by remember { mutableIntStateOf(0) }
    var backupAllTotal by remember { mutableIntStateOf(0) }
    var backupAllCurrentName by remember { mutableStateOf("") }
    var backupToRestore by remember { mutableStateOf<SavedBootBackup?>(null) }
    var backupToDelete by remember { mutableStateOf<SavedBootBackup?>(null) }
    var pendingReboot by remember { mutableStateOf<FlasherRebootOption?>(null) }
    var showResetStockConfirm by remember { mutableStateOf(false) }

    val flashLogScroll = rememberScrollState()

    fun notify(msg: String) {
        scope.launch { snackbarHostState?.showSnackbar(msg) }
    }

    suspend fun refreshDataInternal(forceRefresh: Boolean = false) {
        isLoadingData = true
        try {
            withContext(Dispatchers.IO) {
                val rawEnv = FlasherManager.checkEnvironmentStatus(context, english = en)
                val cachedFreeBytes = SystemProbeCache.readDataStorageFreeBytes(force = forceRefresh)
                val env = if (cachedFreeBytes >= 0L) {
                    rawEnv.copy(
                        dataFreeBytes = cachedFreeBytes,
                        dataFreeGb = (cachedFreeBytes / (1024.0 * 1024.0 * 1024.0)).toFloat()
                    )
                } else rawEnv
                withContext(Dispatchers.Main) { envStatus = env }

                val avb = FlasherManager.probeSlotAndAvbStatus(forceRefresh)
                withContext(Dispatchers.Main) {
                    slotAvb = avb
                    activeSlot = avb.activeSlot
                }

                val parts = FlasherManager.inspectPartitions(forceRefresh)
                withContext(Dispatchers.Main) { partitions = parts }

                val files = FlasherManager.scanDiscoveredFiles()
                withContext(Dispatchers.Main) { discoveredFiles = files }

                val backups = FlasherManager.listBackups(english = en)
                withContext(Dispatchers.Main) {
                    savedBackups = backups
                }
            }
        } finally {
            isLoadingData = false
        }
    }

    fun reloadAllData(forceRefresh: Boolean = false) {
        scope.launch { refreshDataInternal(forceRefresh) }
    }

    fun triggerPullRefresh() {
        if (isPullRefreshing || isFlashing || isBackingUpAll || isValidating) return
        isPullRefreshing = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    refreshDataInternal(forceRefresh = true)
                }
            } finally {
                isPullRefreshing = false
            }
        }
    }

    LaunchedEffect(Unit) { reloadAllData(forceRefresh = false) }

    LaunchedEffect(terminalLogs.size) {
        if (terminalLogs.isNotEmpty() && processLogExpanded) {
            flashLogScroll.animateScrollTo(flashLogScroll.maxValue)
        }
    }

    LaunchedEffect(selectedFile, selectedTargetPartition, en) {
        val f = selectedFile
        if (f != null) {
            isValidating = true
            val res = FlasherManager.validateTargetFile(
                filePath = f.path,
                requestedTarget = selectedTargetPartition,
                context = context,
                english = en
            )
            validationResult = res
            if (res.batteryPercent in 0..100 || res.dataFreeGb >= 0f) {
                envStatus = envStatus.copy(
                    batteryPercent = if (res.batteryPercent in 0..100) res.batteryPercent else envStatus.batteryPercent,
                    dataFreeGb = if (res.dataFreeGb >= 0f) res.dataFreeGb else envStatus.dataFreeGb
                )
            }
            isValidating = false
        } else {
            validationResult = null
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val contentResolver = context.contentResolver
                    var rawDisplayName = "picked_file"
                    contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1 && cursor.moveToFirst()) {
                            rawDisplayName = cursor.getString(nameIndex).orEmpty()
                        }
                    }
                    val safeName = rawDisplayName
                        .substringAfterLast('/')
                        .substringAfterLast('\\')
                        .replace(Regex("[\\x00-\\x1f\\x7f:*?\"<>|]"), "_")
                        .replace("..", "_")
                        .trim(' ', '.')
                        .take(120)
                        .ifBlank { "picked_file" }

                    val picksDir = File(context.cacheDir.canonicalFile, "flasher_picks").canonicalFile
                    withContext(Dispatchers.IO) {
                        if (picksDir.exists()) {
                            picksDir.listFiles()?.forEach { old -> runCatching { old.delete() } }
                        } else {
                            picksDir.mkdirs()
                        }
                    }
                    val cacheFile = File(picksDir, safeName).canonicalFile
                    if (cacheFile.parentFile != picksDir) {
                        throw SecurityException(L("Nama berkas tidak valid.", "Invalid file name."))
                    }
                    withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(cacheFile).use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException(L("Berkas tidak dapat dibuka.", "File cannot be opened."))
                    }

                    val ext = cacheFile.extension.lowercase(Locale.US)
                    val picked = DiscoveredFlashFile(
                        file = cacheFile,
                        name = cacheFile.name,
                        path = cacheFile.absolutePath,
                        sizeBytes = cacheFile.length(),
                        sizeMb = cacheFile.length() / (1024f * 1024f),
                        modifiedDate = cacheFile.lastModified(),
                        isZip = ext == "zip",
                        isImg = ext == "img"
                    )
                    selectedFile = picked
                    selectedTargetPartition = PartitionTarget.fromFileName(cacheFile.name)
                    hashCompareInput = ""
                    extraChecksExpanded = false
                } catch (_: Exception) {
                    notify(L("Gagal memuat berkas yang dipilih.", "Could not load the selected file."))
                }
            }
        }
    }

    val hashInputClean = hashCompareInput.trim().lowercase(Locale.US)
    val currentHashState = remember(validationResult?.sha256, hashInputClean) {
        val computed = validationResult?.sha256.orEmpty()
        when {
            hashInputClean.isEmpty() -> HashCompareState.EMPTY
            !FlasherManager.isValidSha256(computed) -> HashCompareState.UNAVAILABLE
            hashInputClean.length < 8 -> HashCompareState.SHORT
            computed.lowercase(Locale.US).startsWith(hashInputClean) -> HashCompareState.MATCH
            else -> HashCompareState.MISMATCH
        }
    }

    val tabs = remember(en, savedBackups.size, isLoadingData) {
        listOf(
            LynxTabItem(label = L("Pasang", "Install")),
            LynxTabItem(
                label = L("Cadangan & mulai ulang", "Backup & reboot"),
                badge = if (!isLoadingData && savedBackups.isNotEmpty()) savedBackups.size.toString() else null
            )
        )
    }

    val rebootOptions = remember(en, slotAvb.hasDynamicPartitions, cs.primary, sem.warn) {
        listOf(
            FlasherRebootOption(
                mode = "system",
                title = L("Sistem", "System"),
                subtitle = L("Boot normal ke Android", "Normal Android boot"),
                description = L(
                    "Memulai ulang perangkat secara normal ke sistem Android.",
                    "Restarts the device normally into Android."
                ),
                icon = Icons.Rounded.Refresh,
                accent = cs.primary,
                isWarning = false,
                enabled = true
            ),
            FlasherRebootOption(
                mode = "recovery",
                title = "Recovery",
                subtitle = L("TWRP / OFox / Bawaan", "TWRP / OFox / Stock"),
                description = L(
                    "Masuk ke menu pemulihan untuk memulihkan cadangan atau memasang ulang paket.",
                    "Opens recovery to restore backups or flash packages."
                ),
                icon = Icons.Rounded.Build,
                accent = sem.warn,
                isWarning = true,
                enabled = true
            ),
            FlasherRebootOption(
                mode = "bootloader",
                title = "Bootloader",
                subtitle = L("Partisi boot & kernel", "Early boot & kernel"),
                description = L(
                    "Mode hardware awal untuk perintah fastboot pada partisi fisik seperti boot, dtbo, dan recovery.",
                    "Early hardware mode for fastboot commands on physical partitions such as boot, dtbo, and recovery."
                ),
                icon = Icons.Rounded.Usb,
                accent = cs.primary,
                isWarning = false,
                enabled = true
            ),
            FlasherRebootOption(
                mode = "fastbootd",
                title = "Fastbootd (userspace)",
                subtitle = if (slotAvb.hasDynamicPartitions) {
                    L("Partisi dinamis super", "Dynamic super parts")
                } else {
                    L("Tidak didukung di perangkat ini", "Not supported on this device")
                },
                description = L(
                    "Mode fastboot di ruang pemulihan untuk partisi dinamis seperti system, vendor, dan product.",
                    "Userspace fastboot mode for dynamic partitions such as system, vendor, and product."
                ),
                icon = Icons.Rounded.Memory,
                accent = sem.warn,
                isWarning = true,
                enabled = slotAvb.hasDynamicPartitions
            )
        )
    }

    val anyTopBusy = isLoadingData || isValidating || isFlashing || isBackingUpAll
    val hasActiveModal = showGuideSheet ||
        showTargetSheet ||
        showConfirmFlashDialog ||
        showPostFlashDialog ||
        showBackupSheet ||
        showBackupAllDialog ||
        backupToRestore != null ||
        backupToDelete != null ||
        pendingReboot != null ||
        showResetStockConfirm
    val pullRefreshEnabled = !isFlashing &&
        !isBackingUpAll &&
        !isValidating &&
        !hasActiveModal &&
        verifyingPaths.values.none { it }

    val installContent: @Composable () -> Unit = {
        InstallTabContent(
            slotAvb = slotAvb,
            envStatus = envStatus,
            partitions = partitions,
            isLoading = isLoadingData,
            partitionsExpanded = partitionsExpanded,
            onTogglePartitions = { partitionsExpanded = !partitionsExpanded },
            onRefresh = { reloadAllData(forceRefresh = true) },
            onOpenGuide = if (onBack == null) ({ showGuideSheet = true }) else null,
            selectedFile = selectedFile,
            discoveredFiles = discoveredFiles,
            selectedTargetPartition = selectedTargetPartition,
            validationResult = validationResult,
            isValidating = isValidating,
            hashCompareInput = hashCompareInput,
            hashCompareState = currentHashState,
            extraChecksExpanded = extraChecksExpanded,
            autoBackupEnabled = autoBackupEnabled,
            isFlashing = isFlashing,
            flashStepIndex = flashStepIndex,
            flashStepLabel = flashStepLabel,
            terminalLogs = terminalLogs,
            processLogExpanded = processLogExpanded,
            onToggleProcessLog = { processLogExpanded = !processLogExpanded },
            terminalScrollState = flashLogScroll,
            onPickFile = {
                filePickerLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            onSelectDiscoveredFile = { file ->
                selectedFile = file
                selectedTargetPartition = PartitionTarget.fromFileName(file.name)
                hashCompareInput = ""
                extraChecksExpanded = false
            },
            onClearSelectedFile = {
                selectedFile = null
                validationResult = null
                hashCompareInput = ""
                extraChecksExpanded = false
            },
            onOpenTargetSheet = { showTargetSheet = true },
            onToggleExtraChecks = { extraChecksExpanded = !extraChecksExpanded },
            onHashCompareChange = { hashCompareInput = it },
            onToggleAutoBackup = { autoBackupEnabled = it },
            onCopyHashFeedback = {
                notify(L("SHA-256 disalin ke papan klip", "SHA-256 copied to clipboard"))
            },
            onCopyLogFeedback = {
                notify(L("Catatan proses disalin", "Process log copied"))
            },
            onClearLogs = { terminalLogs = emptyList() },
            onRequestFlash = { showConfirmFlashDialog = true },
            en = en
        )
    }

    val backupContent: @Composable () -> Unit = {
        BackupAndRebootTabContent(
            savedBackups = savedBackups,
            partitions = partitions,
            isLoading = isLoadingData,
            isBackingUpAll = isBackingUpAll,
            backupAllIndex = backupAllIndex,
            backupAllTotal = backupAllTotal,
            backupAllCurrentName = backupAllCurrentName,
            integrityResults = integrityResults,
            verifyingPaths = verifyingPaths,
            rebootOptions = rebootOptions,
            onCreateBackup = { showBackupSheet = true },
            onRequestBackupAll = { showBackupAllDialog = true },
            onRestore = { backupToRestore = it },
            onDelete = { backupToDelete = it },
            onVerifyIntegrity = { backup ->
                if (verifyingPaths[backup.path] != true) {
                    verifyingPaths[backup.path] = true
                    scope.launch {
                        val res = FlasherManager.verifyBackupIntegrity(backup.path, english = en)
                        integrityResults[backup.path] = res
                        verifyingPaths[backup.path] = false
                        val feedback = when (res.state) {
                            BackupIntegrityState.VERIFIED -> L("SHA-256 cocok: ${backup.name}", "SHA-256 verified: ${backup.name}")
                            BackupIntegrityState.MISMATCH -> L("SHA-256 tidak cocok: ${backup.name}", "SHA-256 mismatch: ${backup.name}")
                            BackupIntegrityState.NO_SIDECAR -> L("Checksum pembanding belum ada untuk ${backup.name}", "No reference checksum for ${backup.name}")
                            BackupIntegrityState.ERROR -> res.message
                        }
                        notify(feedback)
                    }
                }
            },
            onShare = { backup ->
                try {
                    val file = File(backup.path)
                    if (!file.exists()) {
                        notify(L("Berkas cadangan tidak ditemukan.", "Backup file not found."))
                    } else {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/octet-stream"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, L("Bagikan cadangan partisi", "Share partition backup")))
                    }
                } catch (_: Exception) {
                    notify(L("Gagal membagikan berkas cadangan.", "Could not share backup file."))
                }
            },
            onRebootClick = { option -> pendingReboot = option },
            onRequestResetStock = { showResetStockConfirm = true },
            en = en
        )
    }

    // ── Layout Host: Standalone pinned header + LynxTabPager vs LazyColumn-safe fallback ──
    if (onBack != null) {
        val headerBg = if (isDark) cs.background else cs.surfaceContainerHigh
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
                .statusBarsPadding()
        ) {
            LynxSubscreenTopBar(
                title = L("Flasher & partisi boot", "Flasher & boot partitions"),
                subtitle = L("Kernel & cadangan partisi", "Kernel & partition backups"),
                onBack = onBack,
                backContentDescription = L("Kembali ke Alat", "Back to Tools"),
                categoryIcon = Icons.Rounded.Bolt,
                categoryAccent = cs.primary,
                containerColor = headerBg,
                showDivider = false,
                actions = {
                    IconButton(
                        onClick = { reloadAllData(forceRefresh = true) },
                        enabled = !isLoadingData && !isFlashing && !isBackingUpAll,
                        modifier = Modifier.size(48.dp)
                    ) {
                        SpinningRefreshIcon(
                            isSpinning = isLoadingData,
                            contentDescription = L("Segarkan", "Refresh"),
                            tint = if (isLoadingData) cs.primary else cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = { showGuideSheet = true }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = L("Panduan singkat", "Quick guide"),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            )
            LynxIndeterminateStrip(visible = anyTopBusy)

            LynxTabPager(
                pageCount = 2,
                selectedPage = selectedTab,
                onPageSelected = { selectedTab = it },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                tabRow = { activePage, onSelectPage ->
                    LynxSegmentedTabRow(
                        tabs = tabs,
                        selectedIndex = activePage.coerceIn(0, 1),
                        onSelect = onSelectPage
                    )
                }
            ) { page ->
                LynxPullToRefreshBox(
                    isRefreshing = isPullRefreshing && selectedTab == page,
                    onRefresh = { triggerPullRefresh() },
                    enabled = pullRefreshEnabled,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .navigationBarsPadding()
                            .imePadding(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (page == 0) installContent() else backupContent()
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            if (constraints.hasBoundedHeight) {
                Column(modifier = Modifier.fillMaxSize()) {
                    LynxIndeterminateStrip(visible = anyTopBusy)
                    LynxTabPager(
                        pageCount = 2,
                        selectedPage = selectedTab,
                        onPageSelected = { selectedTab = it },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        tabRow = { activePage, onSelectPage ->
                            LynxSegmentedTabRow(
                                tabs = tabs,
                                selectedIndex = activePage.coerceIn(0, 1),
                                onSelect = onSelectPage
                            )
                        }
                    ) { page ->
                        LynxPullToRefreshBox(
                            isRefreshing = isPullRefreshing && selectedTab == page,
                            onRefresh = { triggerPullRefresh() },
                            enabled = pullRefreshEnabled,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (page == 0) installContent() else backupContent()
                                Spacer(Modifier.height(16.dp))
                            }
                        }
                    }
                }
            } else {
                // Saat hosted di dalam LazyColumn (ToolsTabContent), hindari LynxTabPager weight(1f)
                // pada tinggi tak terbatas agar tidak memicu crash pengukuran Compose.
                val swipeGuard = rememberLynxPagerSwipeGuard()
                val pagerState = rememberPagerState(initialPage = selectedTab.coerceIn(0, 1), pageCount = { 2 })

                LaunchedEffect(selectedTab) {
                    val target = selectedTab.coerceIn(0, 1)
                    if (target != pagerState.currentPage) {
                        pagerState.animateScrollToPage(target, animationSpec = tween(220))
                    }
                }
                LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress) {
                    if (!pagerState.isScrollInProgress && pagerState.settledPage != selectedTab) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = pagerState.settledPage
                    }
                }

                CompositionLocalProvider(LocalLynxPagerSwipeGuard provides swipeGuard) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LynxIndeterminateStrip(visible = anyTopBusy)
                        LynxSegmentedTabRow(
                            tabs = tabs,
                            selectedIndex = pagerState.currentPage.coerceIn(0, 1),
                            onSelect = { target ->
                                selectedTab = target
                                scope.launch {
                                    pagerState.animateScrollToPage(target, animationSpec = tween(220))
                                }
                            }
                        )
                        HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = !swipeGuard.isLocked,
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(animationSpec = tween(200)),
                            flingBehavior = PagerDefaults.flingBehavior(
                                state = pagerState,
                                pagerSnapDistance = PagerSnapDistance.atMost(1)
                            )
                        ) { page ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (page == 0) installContent() else backupContent()
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // ── Quick Guide Bottom Sheet ──────────────────────────────────────────────
    if (showGuideSheet) {
        LynxModalBottomSheet(
            title = L("Panduan singkat flasher", "Quick flasher guide"),
            subtitle = L("Ringkasan aman sebelum menulis partisi", "Key safety tips before writing partitions"),
            onDismiss = { showGuideSheet = false }
        ) {
            SettingsGroupCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GuideSection(
                        title = "1. " + L("Bedanya .zip dan .img", "Difference between .zip and .img"),
                        body = L(
                            "Paket .zip memasang kernel otomatis ke slot aktif. Berkas .img menulis langsung ke satu partisi yang Anda pilih (mis. Boot atau Recovery).",
                            "A .zip package installs automatically to the active slot. An .img writes directly to one chosen partition (such as Boot or Recovery)."
                        )
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)
                    GuideSection(
                        title = "2. " + L("Pemeriksaan sebelum memasang", "Checks before flashing"),
                        body = L(
                            "Pastikan baterai minimal 30%, sisa penyimpanan mencukupi, dan cocokkan SHA-256 jika pengembang menyediakannya.",
                            "Keep battery at least 30%, keep enough free internal storage, and match SHA-256 when provided."
                        )
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)
                    GuideSection(
                        title = "3. " + L("Bedanya Bootloader dan Fastbootd", "Bootloader vs Fastbootd"),
                        body = L(
                            "Bootloader berjalan paling awal untuk partisi fisik (boot, dtbo, recovery). Fastbootd berjalan di ruang pemulihan untuk partisi dinamis (system, vendor, product).",
                            "Bootloader handles early physical partitions (boot, dtbo, recovery). Fastbootd runs in recovery space for dynamic partitions (system, vendor, product)."
                        )
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)
                    GuideSection(
                        title = "4. " + L("Jika perangkat gagal menyala", "If the device fails to boot"),
                        body = L(
                            "Masuk ke Recovery atau Bootloader lalu pulihkan cadangan .img dari folder /sdcard/Lynx/backups/.",
                            "Enter Recovery or Bootloader and restore your .img backup from /sdcard/Lynx/backups/."
                        )
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = { showGuideSheet = false },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(L("Mengerti", "Got it"), fontWeight = FontWeight.SemiBold)
            }
        }
    }

    // ── Target Partition Picker Bottom Sheet (.img) ───────────────────────────
    if (showTargetSheet && selectedFile != null) {
        val f = selectedFile!!
        val pickerTargets = remember(partitions) {
            if (partitions.isNotEmpty()) partitions.map { it.target } else PartitionTarget.entries
        }
        LynxModalBottomSheet(
            title = L("Pilih partisi tujuan", "Choose target partition"),
            subtitle = L("Sesuaikan dengan format berkas ${f.name}", "Match the format of ${f.name}"),
            onDismiss = { showTargetSheet = false }
        ) {
            SettingsGroupCard {
                pickerTargets.forEachIndexed { idx, target ->
                    val partInfo = partitions.firstOrNull { it.target == target }
                    val sizeBytes = partInfo?.sizeBytes ?: 0L
                    val sizeMb = partInfo?.sizeMb ?: 0f
                    val isSelected = selectedTargetPartition == target
                    val sizeOk = if (sizeBytes > 0L && f.sizeBytes > 0L) f.sizeBytes <= sizeBytes else true
                    val magicOk = validationResult?.let { v ->
                        checkMagicCompatibility(v.detectedFormat, target)
                    }

                    val pillText = when {
                        !sizeOk -> L("Kekecilan", "Too small")
                        magicOk == false -> L("Beda format", "Mismatch")
                        isSelected -> L("Dipilih", "Selected")
                        magicOk == null -> L("Memeriksa", "Checking")
                        else -> L("Cocok", "Match")
                    }
                    val pillBg = when {
                        !sizeOk || magicOk == false -> sem.dangerContainer
                        isSelected -> cs.primaryContainer
                        magicOk == null -> cs.surfaceContainerHighest
                        else -> sem.safeContainer
                    }
                    val pillFg = when {
                        !sizeOk || magicOk == false -> sem.onDangerContainer
                        isSelected -> cs.onPrimaryContainer
                        magicOk == null -> cs.onSurfaceVariant
                        else -> sem.onSafeContainer
                    }

                    if (idx > 0) SettingsInsetDivider(startPadding = 16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 58.dp)
                            .background(if (isSelected) cs.primary.copy(alpha = 0.08f) else Color.Transparent)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedTargetPartition = target
                                    showTargetSheet = false
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = target.title,
                                color = if (isSelected) cs.primary else cs.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = buildString {
                                    append(target.localizedDesc(en))
                                    if (sizeMb > 0f) {
                                        append(" · ")
                                        append(String.format(Locale.US, "%.0f MB", sizeMb))
                                    }
                                },
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = pillBg
                        ) {
                            Text(
                                text = pillText,
                                color = pillFg,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = { showTargetSheet = false },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(L("Tutup", "Close"), fontWeight = FontWeight.SemiBold)
            }
        }
    }

    // ── Layered Confirmation Dialog before Flashing ───────────────────────────
    if (showConfirmFlashDialog && selectedFile != null && validationResult != null) {
        val f = selectedFile!!
        val v = validationResult!!
        val hasWarnings = v.warnings.isNotEmpty() || !autoBackupEnabled
        val confirmWord = remember(f.isZip, v.targetPartition, en) {
            if (f.isZip) {
                if (en) "INSTALL" else "PASANG"
            } else {
                v.targetPartition.id.uppercase(Locale.US)
            }
        }
        var riskChecked by remember(showConfirmFlashDialog, hasWarnings) { mutableStateOf(false) }
        var typedWord by remember(showConfirmFlashDialog, hasWarnings) { mutableStateOf("") }
        val gatePassed = !hasWarnings || (riskChecked && typedWord.trim().uppercase(Locale.US) == confirmWord)
        val slotLabel = if (activeSlot.isNotBlank()) "Slot ${activeSlot.removePrefix("_").uppercase(Locale.US)}" else L("Non-A/B", "Non-A/B")

        AlertDialog(
            onDismissRequest = { showConfirmFlashDialog = false },
            properties = DialogProperties(dismissOnClickOutside = false),
            containerColor = cs.surfaceContainerLow,
            shape = RoundedCornerShape(22.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (hasWarnings) Icons.Rounded.WarningAmber else Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = if (hasWarnings) sem.warn else cs.primary
                    )
                    Text(
                        text = if (hasWarnings) {
                            L("Konfirmasi pemasangan berisiko", "Confirm risky installation")
                        } else {
                            L("Konfirmasi pemasangan", "Confirm installation")
                        },
                        color = cs.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = settingsControlTrackColor(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DialogSummaryRow(L("Berkas", "File"), f.name)
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f), thickness = 0.6.dp)
                            DialogSummaryRow(
                                L("Tujuan", "Target"),
                                if (f.isZip) "AnyKernel3 ($slotLabel)" else "${v.targetPartition.title} ($slotLabel)"
                            )
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f), thickness = 0.6.dp)
                            DialogSummaryRow(
                                L("Perlindungan", "Protections"),
                                if (autoBackupEnabled) L("Cadangan + cek ulang", "Backup + verify") else L("Tanpa cadangan otomatis", "No auto backup"),
                                valueColor = if (autoBackupEnabled) sem.safe else sem.warn
                            )
                        }
                    }

                    if (hasWarnings) {
                        val allWarnings = (v.warnings + if (!autoBackupEnabled) listOf(L("Cadangan otomatis dimatikan.", "Automatic backup is turned off.")) else emptyList()).distinct()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = sem.warnContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = L("Peringatan", "Warning"),
                                    color = sem.onWarnContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                                allWarnings.forEach { w ->
                                    Text(
                                        text = "• $w",
                                        color = sem.onWarnContainer,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = sem.dangerContainer.copy(alpha = 0.72f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .toggleable(
                                    value = riskChecked,
                                    role = Role.Checkbox,
                                    onValueChange = { riskChecked = it }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Checkbox(checked = riskChecked, onCheckedChange = null)
                                Text(
                                    text = L(
                                        "Saya mengerti risiko ini dan tetap ingin memasang.",
                                        "I understand this risk and still want to continue."
                                    ),
                                    color = sem.onDangerContainer,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        OutlinedTextField(
                            value = typedWord,
                            onValueChange = { typedWord = it },
                            singleLine = true,
                            label = {
                                Text(
                                    L("Ketik $confirmWord untuk melanjutkan", "Type $confirmWord to continue"),
                                    fontSize = 12.sp
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmFlashDialog = false
                        isFlashing = true
                        flashStepIndex = 1
                        flashStepLabel = L("Memeriksa berkas & perangkat", "Checking file & device")
                        processLogExpanded = true
                        terminalLogs = listOf(FlashLogEntry(FlashLogLevel.INFO, L("Memulai pemasangan…", "Starting installation…")))
                        scope.launch {
                            val (ok, msg) = if (f.isZip) {
                                FlasherManager.flashAnyKernelZip(
                                    zipPath = f.path,
                                    autoBackup = autoBackupEnabled,
                                    onLog = { line -> terminalLogs = terminalLogs + parseFlashLogEntry(line) },
                                    english = en,
                                    onPhase = { idx, _, label ->
                                        scope.launch(Dispatchers.Main) {
                                            if (isFlashing) {
                                                flashStepIndex = idx
                                                flashStepLabel = label
                                            }
                                        }
                                    }
                                )
                            } else {
                                FlasherManager.flashRawImage(
                                    imagePath = f.path,
                                    target = v.targetPartition,
                                    autoBackup = autoBackupEnabled,
                                    onLog = { line -> terminalLogs = terminalLogs + parseFlashLogEntry(line) },
                                    english = en,
                                    onPhase = { idx, _, label ->
                                        scope.launch(Dispatchers.Main) {
                                            if (isFlashing) {
                                                flashStepIndex = idx
                                                flashStepLabel = label
                                            }
                                        }
                                    }
                                )
                            }
                            isFlashing = false
                            flashStepIndex = 0
                            flashStepLabel = ""
                            reloadAllData()
                            if (ok) {
                                showPostFlashDialog = true
                            } else {
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = gatePassed,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasWarnings) sem.danger else cs.primary,
                        contentColor = if (hasWarnings) sem.onDanger else cs.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(L("Pasang sekarang", "Install now"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmFlashDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(L("Batal", "Cancel"))
                }
            }
        )
    }

    // ── Post-Flash Success Dialog ─────────────────────────────────────────────
    if (showPostFlashDialog) {
        AlertDialog(
            onDismissRequest = { showPostFlashDialog = false },
            properties = DialogProperties(dismissOnClickOutside = false),
            containerColor = cs.surfaceContainerLow,
            shape = RoundedCornerShape(22.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = sem.safe)
                    Text(L("Pemasangan selesai", "Installation complete"), color = cs.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = L(
                            "Partisi sudah diperbarui dan diperiksa ulang. Mulai ulang perangkat agar perubahan aktif.",
                            "The partition has been updated and verified. Reboot the device so changes take effect."
                        ),
                        color = cs.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Button(
                        onClick = {
                            showPostFlashDialog = false
                            FlasherManager.rebootDevice("system")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(L("Mulai ulang ke Sistem", "Reboot to System"), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            showPostFlashDialog = false
                            FlasherManager.rebootDevice("recovery")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(L("Mulai ulang ke Recovery", "Reboot to Recovery"), fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showPostFlashDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(L("Nanti", "Later"))
                }
            }
        )
    }

    // ── Create Backup Bottom Sheet (shows ALL detected partitions, never .take(4)) ──
    if (showBackupSheet) {
        val availableTargets = remember(partitions) {
            if (partitions.isNotEmpty()) partitions.map { it.target } else PartitionTarget.entries
        }
        var selectedBackupTarget by remember(showBackupSheet, availableTargets) {
            mutableStateOf(availableTargets.firstOrNull() ?: PartitionTarget.BOOT)
        }
        var isBackingUpNow by remember(showBackupSheet) { mutableStateOf(false) }
        var backupStep by remember(showBackupSheet) { mutableIntStateOf(0) }
        var backupTotal by remember(showBackupSheet) { mutableIntStateOf(3) }
        var backupLabel by remember(showBackupSheet) { mutableStateOf("") }

        LynxModalBottomSheet(
            title = L("Buat cadangan partisi", "Create partition backup"),
            subtitle = "/sdcard/Lynx/backups/",
            onDismiss = { if (!isBackingUpNow) showBackupSheet = false }
        ) {
            SettingsGroupCard {
                availableTargets.forEachIndexed { idx, target ->
                    val partInfo = partitions.firstOrNull { it.target == target }
                    val isSel = selectedBackupTarget == target
                    if (idx > 0) SettingsInsetDivider(startPadding = 52.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .background(if (isSel) cs.primaryContainer.copy(alpha = 0.35f) else Color.Transparent)
                            .selectable(
                                selected = isSel,
                                enabled = !isBackingUpNow,
                                role = Role.RadioButton,
                                onClick = { selectedBackupTarget = target }
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(selected = isSel, onClick = null)
                        Column(Modifier.weight(1f)) {
                            Text(target.title, color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                text = buildString {
                                    append(target.localizedDesc(en))
                                    if (partInfo != null && partInfo.sizeMb > 0f) {
                                        append(" · ")
                                        append(String.format(Locale.US, "%.0f MB", partInfo.sizeMb))
                                    }
                                },
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }
            if (isBackingUpNow) {
                Spacer(Modifier.height(10.dp))
                LynxProgressCard(
                    title = selectedBackupTarget.title,
                    subtitle = backupLabel.ifBlank {
                        L("Mencadangkan & menghitung SHA-256…", "Backing up & computing SHA-256…")
                    },
                    progress = if (backupStep > 0 && backupTotal > 0) {
                        backupStep.toFloat() / backupTotal.toFloat()
                    } else {
                        null
                    },
                    accentColor = cs.primary
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { showBackupSheet = false },
                    enabled = !isBackingUpNow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(L("Batal", "Cancel"))
                }
                Button(
                    onClick = {
                        isBackingUpNow = true
                        backupStep = 1
                        backupTotal = 3
                        backupLabel = L("Memeriksa ruang penyimpanan…", "Checking storage space…")
                        scope.launch {
                            val (ok, msg) = FlasherManager.createPartitionBackup(
                                target = selectedBackupTarget,
                                english = en,
                                onPhase = { idx, total, label ->
                                    scope.launch(Dispatchers.Main) {
                                        if (isBackingUpNow) {
                                            backupStep = idx
                                            backupTotal = total
                                            backupLabel = label
                                        }
                                    }
                                }
                            )
                            isBackingUpNow = false
                            showBackupSheet = false
                            refreshDataInternal()
                            notify(msg)
                            if (!ok) Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !isBackingUpNow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(L("Cadangkan", "Back up"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // ── Backup All Confirmation Dialog ────────────────────────────────────────
    if (showBackupAllDialog) {
        val totalMb = partitions.sumOf { it.sizeMb.toDouble() }
        LynxConfirmDialog(
            title = L("Cadangkan semua partisi boot?", "Back up all boot partitions?"),
            message = L(
                "Akan menyalin ${partitions.size} partisi (~${String.format(Locale.US, "%.0f", totalMb)} MB) ke /sdcard/Lynx/backups/ beserta berkas .sha256.",
                "Copies ${partitions.size} partitions (~${String.format(Locale.US, "%.0f", totalMb)} MB) to /sdcard/Lynx/backups/ with .sha256 files."
            ),
            confirmLabel = if (isBackingUpAll) L("Mencadangkan...", "Backing up...") else L("Mulai cadangkan", "Start backup"),
            dismissLabel = L("Batal", "Cancel"),
            icon = Icons.Rounded.Save,
            onConfirm = {
                if (isBackingUpAll) return@LynxConfirmDialog
                showBackupAllDialog = false
                isBackingUpAll = true
                backupAllTotal = partitions.size
                backupAllIndex = 0
                backupAllCurrentName = ""
                scope.launch {
                    var okCount = 0
                    val failedNames = mutableListOf<String>()
                    partitions.forEachIndexed { idx, p ->
                        backupAllIndex = idx + 1
                        backupAllCurrentName = p.target.title
                        val (ok, _) = FlasherManager.createPartitionBackup(p.target, english = en)
                        if (ok) okCount++ else failedNames.add(p.target.title)
                    }
                    isBackingUpAll = false
                    backupAllIndex = 0
                    backupAllTotal = 0
                    backupAllCurrentName = ""
                    refreshDataInternal()
                    val summary = if (failedNames.isEmpty()) {
                        L("$okCount partisi berhasil dicadangkan.", "$okCount partitions backed up.")
                    } else {
                        val failedList = failedNames.joinToString(", ")
                        L(
                            "$okCount berhasil, ${failedNames.size} gagal ($failedList).",
                            "$okCount succeeded, ${failedNames.size} failed ($failedList)."
                        )
                    }
                    notify(summary)
                }
            },
            onDismiss = { showBackupAllDialog = false }
        )
    }

    // ── Restore Backup Confirmation Dialog ────────────────────────────────────
    backupToRestore?.let { b ->
        LynxConfirmDialog(
            title = L("Pulihkan cadangan ini?", "Restore this backup?"),
            message = L(
                "Partisi '${b.partitionType.title}' akan ditimpa dengan '${b.name}' (${String.format(Locale.US, "%.1f", b.sizeMb)} MB). Cadangan otomatis dan pemeriksaan SHA-256 dijalankan sebelum penulisan.",
                "Partition '${b.partitionType.title}' will be overwritten with '${b.name}' (${String.format(Locale.US, "%.1f", b.sizeMb)} MB). Auto backup and SHA-256 check run before writing."
            ),
            confirmLabel = L("Pulihkan", "Restore"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.Restore,
            onConfirm = {
                val path = b.path
                val target = b.partitionType
                backupToRestore = null
                selectedTab = 0
                isFlashing = true
                flashStepIndex = 1
                flashStepLabel = L("Memeriksa integritas cadangan", "Checking backup integrity")
                processLogExpanded = true
                terminalLogs = listOf(FlashLogEntry(FlashLogLevel.INFO, L("Memulai pemulihan cadangan…", "Starting backup restore…")))
                scope.launch {
                    val (ok, msg) = FlasherManager.restoreBackup(
                        backupPath = path,
                        target = target,
                        onLog = { line -> terminalLogs = terminalLogs + parseFlashLogEntry(line) },
                        english = en,
                        onPhase = { idx, _, label ->
                            scope.launch(Dispatchers.Main) {
                                if (isFlashing) {
                                    flashStepIndex = idx
                                    flashStepLabel = label
                                }
                            }
                        }
                    )
                    isFlashing = false
                    flashStepIndex = 0
                    flashStepLabel = ""
                    reloadAllData()
                    if (ok) showPostFlashDialog = true else notify(msg)
                }
            },
            onDismiss = { backupToRestore = null }
        )
    }

    // ── Delete Backup Confirmation Dialog ─────────────────────────────────────
    backupToDelete?.let { b ->
        LynxConfirmDialog(
            title = L("Hapus cadangan?", "Delete backup?"),
            message = "${b.name} (${String.format(Locale.US, "%.1f", b.sizeMb)} MB) " +
                L("akan dihapus permanen beserta berkas .sha256 jika ada.", "will be deleted permanently along with its .sha256 file if present."),
            confirmLabel = L("Hapus", "Delete"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.DeleteOutline,
            onConfirm = {
                val path = b.path
                backupToDelete = null
                scope.launch {
                    val ok = FlasherManager.deleteBackup(path)
                    integrityResults.remove(path)
                    refreshDataInternal()
                    notify(
                        if (ok) L("Cadangan dihapus", "Backup deleted")
                        else L("Gagal menghapus cadangan", "Failed to delete backup")
                    )
                }
            },
            onDismiss = { backupToDelete = null }
        )
    }

    // ── Reboot Confirmation Dialog ────────────────────────────────────────────
    pendingReboot?.let { opt ->
        LynxConfirmDialog(
            title = L("Mulai ulang ke ${opt.title}?", "Reboot to ${opt.title}?"),
            message = opt.description,
            confirmLabel = L("Mulai ulang", "Reboot"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = opt.mode != "system",
            accentColor = opt.accent,
            icon = opt.icon,
            onConfirm = {
                val mode = opt.mode
                pendingReboot = null
                if (!FlasherManager.rebootDevice(mode)) {
                    notify(L("Gagal memulai ulang ke ${opt.title}", "Failed to reboot to ${opt.title}"))
                }
            },
            onDismiss = { pendingReboot = null }
        )
    }

    // ── Reset Kernel Tuning Confirmation Dialog ───────────────────────────────
    if (showResetStockConfirm) {
        LynxConfirmDialog(
            title = L("Reset tuning ke bawaan?", "Reset tuning to stock?"),
            message = L(
                "Seluruh parameter CPU, GPU, thermal, dan I/O dikembalikan ke standar bawaan tanpa mengubah partisi flash.",
                "CPU, GPU, thermal, and I/O tuning values return to stock defaults without touching flash partitions."
            ),
            confirmLabel = L("Reset", "Reset"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = false,
            accentColor = sem.safe,
            icon = Icons.Rounded.RestartAlt,
            onConfirm = {
                viewModel.resetKernelToStock()
                showResetStockConfirm = false
            },
            onDismiss = { showResetStockConfirm = false }
        )
    }
}

// ── Tab 0: Pasang ─────────────────────────────────────────────────────────────

@Composable
private fun InstallTabContent(
    slotAvb: SlotAndAvbStatus,
    envStatus: FlashEnvironmentStatus,
    partitions: List<PartitionBlockInfo>,
    isLoading: Boolean,
    partitionsExpanded: Boolean,
    onTogglePartitions: () -> Unit,
    onRefresh: () -> Unit,
    onOpenGuide: (() -> Unit)?,
    selectedFile: DiscoveredFlashFile?,
    discoveredFiles: List<DiscoveredFlashFile>,
    selectedTargetPartition: PartitionTarget,
    validationResult: ImageValidationResult?,
    isValidating: Boolean,
    hashCompareInput: String,
    hashCompareState: HashCompareState,
    extraChecksExpanded: Boolean,
    autoBackupEnabled: Boolean,
    isFlashing: Boolean,
    flashStepIndex: Int,
    flashStepLabel: String,
    terminalLogs: List<FlashLogEntry>,
    processLogExpanded: Boolean,
    onToggleProcessLog: () -> Unit,
    terminalScrollState: androidx.compose.foundation.ScrollState,
    onPickFile: () -> Unit,
    onSelectDiscoveredFile: (DiscoveredFlashFile) -> Unit,
    onClearSelectedFile: () -> Unit,
    onOpenTargetSheet: () -> Unit,
    onToggleExtraChecks: () -> Unit,
    onHashCompareChange: (String) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onCopyHashFeedback: () -> Unit,
    onCopyLogFeedback: () -> Unit,
    onClearLogs: () -> Unit,
    onRequestFlash: () -> Unit,
    en: Boolean
) {
    fun L(id: String, eng: String) = if (en) eng else id
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    val slotSummary = remember(slotAvb, partitions.size, isLoading, en) {
        if (isLoading) {
            L("Memeriksa slot & partisi…", "Checking slots & partitions…")
        } else {
            val base = if (slotAvb.isAbDevice) {
                val active = slotAvb.activeSlot.removePrefix("_").uppercase(Locale.US)
                val inactive = slotAvb.inactiveSlot.removePrefix("_").uppercase(Locale.US)
                L(
                    "Slot $active aktif · Slot $inactive tidak aktif · ${partitions.size} partisi",
                    "Slot $active active · Slot $inactive inactive · ${partitions.size} partitions"
                )
            } else {
                L(
                    "Non-A/B · ${partitions.size} partisi ditemukan",
                    "Non-A/B · ${partitions.size} partitions found"
                )
            }
            val vb = when {
                slotAvb.vbmetaDeviceState.isNotBlank() -> "AVB ${slotAvb.vbmetaDeviceState}"
                slotAvb.verifiedBootState.isNotBlank() -> "AVB ${slotAvb.verifiedBootState}"
                else -> ""
            }
            if (vb.isNotBlank()) "$base · $vb" else base
        }
    }

    // Card 1: Status perangkat & daftar partisi fisik
    SettingsGroupCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = L("Status perangkat", "Device status"),
                        color = cs.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = slotSummary,
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                if (onOpenGuide != null) {
                    IconButton(onClick = onOpenGuide, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = L("Panduan singkat", "Quick guide"),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading && !isFlashing,
                    modifier = Modifier.size(48.dp)
                ) {
                    SpinningRefreshIcon(
                        isSpinning = isLoading,
                        contentDescription = L("Pindai ulang", "Rescan"),
                        tint = cs.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val battLoading = isLoading && !envStatus.isBatteryKnown
                val battVal = if (envStatus.isBatteryKnown) "${envStatus.batteryPercent}%" else "—"
                val battSub = when {
                    !envStatus.isBatteryKnown -> L("Tidak terbaca", "Unknown")
                    envStatus.isBatteryLow -> L("Isi dulu", "Charge first")
                    envStatus.isCharging -> L("Mengisi", "Charging")
                    else -> L("Cukup", "Good")
                }
                val battTone = if (!envStatus.isBatteryKnown || envStatus.isBatteryLow) sem.warn else sem.safe

                val dataLoading = isLoading && !envStatus.isDataKnown
                val dataVal = if (envStatus.isDataKnown) String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.1f GB", envStatus.dataFreeGb) else "—"
                val dataSub = when {
                    !envStatus.isDataKnown -> L("Tidak terbaca", "Unknown")
                    envStatus.isDataLow -> L("Penuh", "Very low")
                    envStatus.isDataTight -> L("Menipis", "Low")
                    else -> L("Lega", "OK")
                }
                val dataTone = when {
                    !envStatus.isDataKnown || envStatus.isDataTight -> sem.warn
                    else -> sem.safe
                }

                StatusMetricTile(
                    label = L("Baterai", "Battery"),
                    value = battVal,
                    caption = battSub,
                    tone = battTone,
                    isLoading = battLoading,
                    modifier = Modifier.weight(1f)
                )
                StatusMetricTile(
                    label = L("Ruang", "Storage"),
                    value = dataVal,
                    caption = dataSub,
                    tone = dataTone,
                    isLoading = dataLoading,
                    modifier = Modifier.weight(1f)
                )
                StatusMetricTile(
                    label = L("Cadangan", "Auto backup"),
                    value = if (autoBackupEnabled) L("Aktif", "On") else L("Mati", "Off"),
                    caption = if (autoBackupEnabled) L("Otomatis", "Safe") else L("Hati-hati", "Risk"),
                    tone = if (autoBackupEnabled) sem.safe else sem.warn,
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                onClick = onTogglePartitions,
                shape = RoundedCornerShape(12.dp),
                color = settingsControlTrackColor(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isLoading && partitions.isEmpty()) {
                            L("Memeriksa slot & partisi…", "Checking slots & partitions…")
                        } else {
                            L("Lihat daftar partisi fisik (${partitions.size})", "View physical partitions (${partitions.size})")
                        },
                        color = cs.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Icon(
                        imageVector = if (partitionsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = partitionsExpanded,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (slotAvb.vbmetaDigestPrefix.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = settingsControlTrackColor(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "VBMeta: ${slotAvb.vbmetaDigestPrefix}…" +
                                    if (slotAvb.flashLocked == "1") " · ${L("Bootloader terkunci", "Locked")}"
                                    else if (slotAvb.flashLocked == "0") " · ${L("Bootloader terbuka", "Unlocked")}"
                                    else "",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (isLoading && partitions.isEmpty()) {
                        LynxSkeletonList(rowCount = 3, showIcon = false)
                    } else if (partitions.isEmpty()) {
                        Text(
                            text = L(
                                "Tidak ada partisi boot fisik yang dapat dibaca pada perangkat ini.",
                                "No physical boot partitions are readable on this device."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            partitions.forEach { part ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = settingsControlTrackColor(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = part.target.title,
                                                color = cs.onSurface,
                                                fontSize = 12.8.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${part.target.localizedDesc(en)} · ${part.nodePath}",
                                                color = cs.onSurfaceVariant,
                                                fontSize = 10.8.sp,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = String.format(Locale.US, "%.0f MB", part.sizeMb),
                                            color = cs.onSurface,
                                            fontSize = 11.5.sp,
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
    }

    // Card 2: Pilih & pasang berkas
    SettingsGroupLabel(L("Pasang kernel atau image", "Install kernel or image"))
    SettingsGroupCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = L(
                    "Pilih paket .zip (AnyKernel3) atau image partisi .img.",
                    "Choose an AnyKernel3 .zip package or a partition .img image."
                ),
                color = cs.onSurfaceVariant,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )

            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPickFile()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = L("Pilih berkas dari perangkat", "Choose file from device"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (selectedFile == null) {
                if (isLoading && discoveredFiles.isEmpty()) {
                    Text(
                        text = L("Terbaru di Download", "Recent in Download"),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    LynxSkeletonList(rowCount = 2, showIcon = true)
                } else if (discoveredFiles.isNotEmpty()) {
                    Text(
                        text = L("Terbaru di Download", "Recent in Download"),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .guardParentPagerSwipe()
                    ) {
                        items(discoveredFiles.take(10), key = { it.path }) { f ->
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectDiscoveredFile(f)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = settingsControlTrackColor(),
                                modifier = Modifier.width(172.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (f.isZip) cs.primaryContainer else cs.surfaceContainerHighest
                                        ) {
                                            Text(
                                                text = if (f.isZip) "ZIP" else "IMG",
                                                color = if (f.isZip) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.1f MB", f.sizeMb),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    Text(
                                        text = f.name,
                                        color = cs.onSurface,
                                        fontSize = 12.2.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val f = selectedFile
                val v = validationResult
                val hashMismatch = hashCompareState == HashCompareState.MISMATCH
                val hardBlock = !isValidating && (v == null || !v.isValid || hashMismatch)
                val hasWarn = !isValidating && !hardBlock && v != null &&
                    (v.warnings.isNotEmpty() || !autoBackupEnabled)

                val statusKind = when {
                    hardBlock -> InstallStatusKind.BLOCKED
                    hasWarn -> InstallStatusKind.REVIEW
                    else -> InstallStatusKind.READY
                }
                val borderTint = when {
                    isValidating -> cs.outlineVariant
                    statusKind == InstallStatusKind.BLOCKED -> sem.danger.copy(alpha = 0.55f)
                    statusKind == InstallStatusKind.REVIEW -> sem.warn.copy(alpha = 0.55f)
                    else -> sem.safe.copy(alpha = 0.48f)
                }
                val statusLabel = when {
                    isValidating -> L("Memeriksa…", "Checking…")
                    statusKind == InstallStatusKind.BLOCKED -> L("Diblokir", "Blocked")
                    statusKind == InstallStatusKind.REVIEW -> L("Perlu diperiksa", "Needs review")
                    else -> L("Siap dipasang", "Ready")
                }
                val statusReason = when {
                    isValidating -> ""
                    hashMismatch -> L("Kode SHA-256 tidak cocok dengan berkas ini.", "SHA-256 does not match this file.")
                    v != null && v.errors.isNotEmpty() -> v.errors.first()
                    v != null && v.warnings.isNotEmpty() -> v.warnings.first()
                    !autoBackupEnabled -> L("Cadangan otomatis tidak aktif.", "Automatic backup is off.")
                    else -> ""
                }

                val formatCheckOk = v != null && v.isMagicSafe
                val sizeCheckOk = v != null && v.isSizeSafe
                val envCheckOk = v != null && v.isEnvironmentSafe
                val passedChecks = listOf(formatCheckOk, sizeCheckOk, envCheckOk).count { it }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsControlTrackColor(),
                    border = BorderStroke(1.dp, borderTint),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // File header + clear button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = f.name,
                                    color = cs.onSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.2f MB", f.sizeMb) + " · " +
                                        if (f.isZip) L("Paket kernel otomatis (.zip)", "Auto kernel package (.zip)")
                                        else L("Image partisi (.img)", "Partition image (.img)"),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                            }
                            IconButton(onClick = onClearSelectedFile, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = L("Batal pilih", "Clear file"),
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (isValidating) {
                            LynxProgressCard(
                                title = L("Menghitung SHA-256…", "Computing SHA-256…"),
                                subtitle = L(
                                    "Memeriksa format, ukuran & kondisi perangkat",
                                    "Checking format, size & device state"
                                ),
                                progress = null,
                                accentColor = cs.primary
                            )
                        } else {
                            // Single status pill
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val (pillBg, pillFg) = when (statusKind) {
                                    InstallStatusKind.BLOCKED -> sem.dangerContainer to sem.onDangerContainer
                                    InstallStatusKind.REVIEW -> sem.warnContainer to sem.onWarnContainer
                                    InstallStatusKind.READY -> sem.safeContainer to sem.onSafeContainer
                                }
                                Surface(shape = RoundedCornerShape(999.dp), color = pillBg) {
                                    Text(
                                        text = statusLabel,
                                        color = pillFg,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                if (f.isZip) {
                                    val slotTxt = if (slotAvb.isAbDevice) {
                                        L(
                                            "Slot ${slotAvb.activeSlot.removePrefix("_").uppercase(Locale.US)} otomatis",
                                            "Active slot ${slotAvb.activeSlot.removePrefix("_").uppercase(Locale.US)}"
                                        )
                                    } else {
                                        L("Partisi boot aktif", "Active boot partition")
                                    }
                                    Text(
                                        text = slotTxt,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                        }

                        // Concise reason banner when warned or blocked
                        if (statusReason.isNotBlank()) {
                            val bg = if (hardBlock) sem.dangerContainer else sem.warnContainer
                            val fg = if (hardBlock) sem.onDangerContainer else sem.onWarnContainer
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = bg,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (hardBlock) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = fg,
                                        modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                    )
                                    Text(
                                        text = statusReason,
                                        color = fg,
                                        fontSize = 11.8.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = if (hardBlock) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        // Single tappable target partition row for .img (opens bottom sheet)
                        if (f.isImg) {
                            val suggested = PartitionTarget.fromFileName(f.name)
                            Surface(
                                onClick = onOpenTargetSheet,
                                shape = RoundedCornerShape(12.dp),
                                color = if (LocalLynxThemeDark.current) cs.surfaceContainer else cs.surfaceContainerLowest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = L("Partisi tujuan", "Target partition"),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = selectedTargetPartition.title +
                                                if (suggested == selectedTargetPartition) " · ${L("otomatis", "auto")}" else "",
                                            color = cs.onSurface,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Collapsed-by-default extra checks & SHA-256 accordion
                        val accordionSummary = when {
                            isValidating || v == null -> L("Menunggu pemeriksaan", "Waiting for check")
                            hashMismatch -> L("beda", "mismatch")
                            else -> L("$passedChecks/3 aman", "$passedChecks/3 ok")
                        }
                        Surface(
                            onClick = onToggleExtraChecks,
                            shape = RoundedCornerShape(12.dp),
                            color = if (LocalLynxThemeDark.current) cs.surfaceContainer else cs.surfaceContainerLowest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = L("Pemeriksaan tambahan & SHA-256", "Extra checks & SHA-256") + " · $accordionSummary",
                                    color = cs.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                                )
                                Icon(
                                    imageVector = if (extraChecksExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = extraChecksExpanded && v != null,
                            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
                        ) {
                            if (v != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (LocalLynxThemeDark.current) cs.surfaceContainer else cs.surfaceContainerLowest,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CheckDetailRow(
                                            label = L("Format berkas", "File format"),
                                            value = if (formatCheckOk) L("Sesuai", "Valid") else L("Tidak cocok", "Mismatch"),
                                            isOk = formatCheckOk,
                                            isWarn = false,
                                            hint = humanReadableFormat(v.detectedFormat, v.magicHeader, en)
                                        )
                                        CheckDetailRow(
                                            label = L("Ukuran terhadap partisi", "Size vs partition"),
                                            value = if (f.isZip) {
                                                if (sizeCheckOk) L("Aman", "OK") else L("Kosong", "Empty")
                                            } else if (sizeCheckOk) {
                                                L("Muat", "Fits")
                                            } else {
                                                L("Terlalu besar", "Too large")
                                            },
                                            isOk = sizeCheckOk,
                                            isWarn = false,
                                            hint = if (!f.isZip && v.targetPartitionSizeMb > 0f) {
                                                String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.2f MB / %.1f MB", v.fileSizeMb, v.targetPartitionSizeMb)
                                            } else {
                                                String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.2f MB", v.fileSizeMb)
                                            }
                                        )
                                        CheckDetailRow(
                                            label = L("Baterai & penyimpanan", "Battery & storage"),
                                            value = if (envCheckOk) L("Memenuhi", "OK") else L("Periksa", "Check"),
                                            isOk = envCheckOk,
                                            isWarn = !envCheckOk,
                                            hint = buildString {
                                                append(if (v.batteryPercent >= 0) "${v.batteryPercent}%" else L("Baterai ?", "Battery ?"))
                                                append(" · ")
                                                append(
                                                    if (v.dataFreeGb >= 0f) String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.1f GB", v.dataFreeGb)
                                                    else L("Ruang ?", "Storage ?")
                                                )
                                            }
                                        )

                                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "SHA-256: " + if (FlasherManager.isValidSha256(v.sha256)) {
                                                    "${v.sha256.take(14)}…"
                                                } else {
                                                    L("Tidak tersedia", "Unavailable")
                                                },
                                                color = cs.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = {
                                                    if (FlasherManager.isValidSha256(v.sha256)) {
                                                        scope.launch {
                                                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("sha256", v.sha256)))
                                                        }
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onCopyHashFeedback()
                                                    }
                                                },
                                                enabled = FlasherManager.isValidSha256(v.sha256),
                                                modifier = Modifier.heightIn(min = 44.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp)
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(L("Salin", "Copy"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }

                                        val focusManager = LocalFocusManager.current
                                        OutlinedTextField(
                                            value = hashCompareInput,
                                            onValueChange = onHashCompareChange,
                                            singleLine = true,
                                            placeholder = {
                                                Text(
                                                    L("Opsional: tempel SHA-256 pembanding…", "Optional: paste expected SHA-256…"),
                                                    fontSize = 11.5.sp
                                                )
                                            },
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                            trailingIcon = if (hashCompareInput.isNotEmpty()) {
                                                {
                                                    IconButton(onClick = { onHashCompareChange("") }, modifier = Modifier.size(44.dp)) {
                                                        Icon(Icons.Rounded.Close, contentDescription = L("Bersihkan", "Clear"), modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            } else null,
                                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        when (hashCompareState) {
                                            HashCompareState.MATCH -> Text(
                                                L("SHA-256 cocok dengan berkas ini.", "SHA-256 matches this file."),
                                                color = sem.safe,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            HashCompareState.MISMATCH -> Text(
                                                L("SHA-256 tidak cocok. Pemasangan diblokir.", "SHA-256 mismatch. Installation blocked."),
                                                color = sem.danger,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            HashCompareState.SHORT -> Text(
                                                L("Masukkan minimal 8 karakter awal SHA-256.", "Enter at least 8 leading SHA-256 characters."),
                                                color = cs.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                            HashCompareState.UNAVAILABLE -> Text(
                                                L("SHA-256 berkas belum terbaca untuk dibandingkan.", "File SHA-256 unavailable for comparison."),
                                                color = sem.warn,
                                                fontSize = 11.sp
                                            )
                                            HashCompareState.EMPTY -> Unit
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)

                        // Visible auto-backup switch
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .toggleable(
                                    value = autoBackupEnabled,
                                    role = Role.Switch,
                                    onValueChange = onToggleAutoBackup
                                )
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = L("Cadangkan otomatis sebelum pasang", "Back up automatically before flashing"),
                                    color = cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = L("Batal otomatis bila cadangan gagal", "Stops immediately if backup fails"),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.2.sp
                                )
                            }
                            Switch(checked = autoBackupEnabled, onCheckedChange = null)
                        }

                        // Main install CTA
                        val flashBtnBg = if (hasWarn) sem.danger else cs.primary
                        val flashBtnFg = if (hasWarn) cs.onError else cs.onPrimary
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onRequestFlash()
                            },
                            enabled = !isFlashing && !isValidating && !hardBlock,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = flashBtnBg,
                                contentColor = flashBtnFg,
                                disabledContainerColor = if (isFlashing) flashBtnBg.copy(alpha = 0.85f) else cs.onSurface.copy(alpha = 0.12f),
                                disabledContentColor = if (isFlashing) flashBtnFg else cs.onSurface.copy(alpha = 0.38f)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            if (isFlashing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = flashBtnFg
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(L("Sedang memasang…", "Installing…"), fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        hardBlock -> L("Tidak dapat dipasang", "Cannot install")
                                        hasWarn -> L("Periksa risiko & pasang", "Review risk & install")
                                        else -> L("Periksa & pasang", "Review & install")
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // 5-step animated flash progress card above the collapsible log viewer
            if (isFlashing) {
                FlasherProcessProgressCard(
                    stepIndex = flashStepIndex,
                    stepLabel = flashStepLabel,
                    en = en
                )
            }

            // Collapsible process log viewer (raw command details strictly inside here)
            if (terminalLogs.isNotEmpty() || isFlashing) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = settingsControlTrackColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onToggleProcessLog)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = L("Catatan proses", "Process log"),
                                    color = cs.onSurface,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    imageVector = if (processLogExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        val joined = terminalLogs.joinToString("\n") { it.text }
                                        scope.launch {
                                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("flash_log", joined)))
                                        }
                                        onCopyLogFeedback()
                                    },
                                    modifier = Modifier.heightIn(min = 38.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Text(L("Salin", "Copy"), fontSize = 11.5.sp)
                                }
                                if (!isFlashing) {
                                    TextButton(
                                        onClick = onClearLogs,
                                        modifier = Modifier.heightIn(min = 38.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) {
                                        Text(L("Bersihkan", "Clear"), fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = processLogExpanded,
                            enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                            exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 96.dp, max = 200.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (LocalLynxThemeDark.current) cs.surfaceContainerLowest else cs.surfaceContainerHigh)
                                    .guardParentPagerSwipe()
                                    .horizontalScroll(rememberScrollState())
                                    .verticalScroll(terminalScrollState)
                                    .padding(10.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    terminalLogs.forEach { entry ->
                                        val color = when (entry.level) {
                                            FlashLogLevel.OK -> sem.safe
                                            FlashLogLevel.ERROR -> sem.danger
                                            FlashLogLevel.WARN -> sem.warn
                                            FlashLogLevel.INFO -> cs.onSurfaceVariant
                                        }
                                        Text(
                                            text = entry.text,
                                            color = color,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 15.sp,
                                            softWrap = false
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

// ── Tab 1: Cadangan & mulai ulang ─────────────────────────────────────────────

@Composable
private fun BackupAndRebootTabContent(
    savedBackups: List<SavedBootBackup>,
    partitions: List<PartitionBlockInfo>,
    isLoading: Boolean,
    isBackingUpAll: Boolean,
    backupAllIndex: Int,
    backupAllTotal: Int,
    backupAllCurrentName: String,
    integrityResults: Map<String, BackupIntegrityResult>,
    verifyingPaths: Map<String, Boolean>,
    rebootOptions: List<FlasherRebootOption>,
    onCreateBackup: () -> Unit,
    onRequestBackupAll: () -> Unit,
    onRestore: (SavedBootBackup) -> Unit,
    onDelete: (SavedBootBackup) -> Unit,
    onVerifyIntegrity: (SavedBootBackup) -> Unit,
    onShare: (SavedBootBackup) -> Unit,
    onRebootClick: (FlasherRebootOption) -> Unit,
    onRequestResetStock: () -> Unit,
    en: Boolean
) {
    fun L(id: String, eng: String) = if (en) eng else id
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val totalMb = savedBackups.sumOf { it.sizeMb.toDouble() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isLoading && savedBackups.isEmpty()) {
                L("Cadangan partisi", "Saved backups")
            } else {
                L("Cadangan partisi (${savedBackups.size})", "Saved backups (${savedBackups.size})")
            },
            color = cs.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (!isLoading && savedBackups.isNotEmpty()) {
            Text(
                text = String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.0f MB", totalMb),
                color = cs.onSurfaceVariant,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }

    SettingsGroupCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = L(
                    "Tersimpan di /sdcard/Lynx/backups/. Disarankan menyimpan 2 cadangan terbaru per partisi agar ruang tetap lega.",
                    "Stored in /sdcard/Lynx/backups/. Keeping the 2 newest backups per partition helps preserve storage."
                ),
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.5.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCreateBackup()
                    },
                    enabled = !isBackingUpAll,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L("Buat cadangan", "New backup"), fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                if (partitions.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRequestBackupAll()
                        },
                        enabled = !isBackingUpAll,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        if (isBackingUpAll) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(L("Semua", "All"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (isBackingUpAll) {
                val safeTotal = backupAllTotal.coerceAtLeast(1)
                val safeIdx = backupAllIndex.coerceIn(0, safeTotal)
                val titleTxt = if (safeIdx > 0 && backupAllCurrentName.isNotBlank()) {
                    "$safeIdx / $safeTotal · $backupAllCurrentName"
                } else {
                    L("Menyiapkan cadangan semua partisi…", "Preparing batch backup…")
                }
                LynxProgressCard(
                    title = titleTxt,
                    subtitle = L("Menyalin partisi & menghitung SHA-256…", "Copying partitions & computing SHA-256…"),
                    progress = if (safeIdx > 0) safeIdx.toFloat() / safeTotal.toFloat() else null,
                    accentColor = cs.primary
                )
            }

            if (isLoading && savedBackups.isEmpty()) {
                LynxSkeletonList(rowCount = 3, showIcon = false)
            } else if (savedBackups.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = settingsControlTrackColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = L("Belum ada cadangan", "No backups yet"),
                            color = cs.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = L(
                                "Buat cadangan sebelum mencoba kernel atau image partisi baru.",
                                "Create a backup before trying a new kernel or partition image."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 11.8.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedBackups.forEach { backup ->
                        val integrity = integrityResults[backup.path]
                        val isVerifying = verifyingPaths[backup.path] == true
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = settingsControlTrackColor(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f).padding(end = 6.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = cs.primaryContainer
                                            ) {
                                                Text(
                                                    text = backup.partitionType.title,
                                                    color = cs.onPrimaryContainer,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (backup.hasSha256Sidecar) {
                                                Text(
                                                    text = "SHA-256",
                                                    color = sem.safe,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = backup.name,
                                            color = cs.onSurface,
                                            fontSize = 12.6.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${String.format(if (en) Locale.US else Locale.forLanguageTag("id-ID"), "%.1f", backup.sizeMb)} MB · ${backup.dateFormatted}",
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.2.sp
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDelete(backup) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = L("Hapus", "Delete"),
                                            tint = sem.danger,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                if (integrity != null) {
                                    val (bg, fg) = when (integrity.state) {
                                        BackupIntegrityState.VERIFIED -> sem.safeContainer to sem.onSafeContainer
                                        BackupIntegrityState.MISMATCH, BackupIntegrityState.ERROR -> sem.dangerContainer to sem.onDangerContainer
                                        BackupIntegrityState.NO_SIDECAR -> sem.warnContainer to sem.onWarnContainer
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = bg,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = integrity.message,
                                            color = fg,
                                            fontSize = 11.2.sp,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { onRestore(backup) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp)
                                    ) {
                                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(L("Pulihkan", "Restore"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }

                                    OutlinedButton(
                                        onClick = { onVerifyIntegrity(backup) },
                                        enabled = !isVerifying,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        if (isVerifying) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp)
                                            Spacer(Modifier.width(6.dp))
                                            Text(L("Memeriksa…", "Checking…"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        } else {
                                            Text(L("Cek SHA-256", "Check SHA-256"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = { onShare(backup) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = L("Bagikan", "Share"), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Reboot section (Bootloader vs Fastbootd clearly separated)
    SettingsGroupLabel(
        text = L("Mulai ulang ke mode lain", "Reboot to another mode"),
        color = sem.danger
    )
    SettingsGroupCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = L(
                    "Bootloader untuk partisi fisik (boot, dtbo, recovery); Fastbootd untuk partisi dinamis.",
                    "Bootloader handles physical partitions; Fastbootd handles dynamic ones."
                ),
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.5.sp
            )

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 330.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rebootOptions.forEach { opt ->
                            RebootModeRow(opt) { onRebootClick(opt) }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rebootOptions.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { opt ->
                                    RebootModeTile(
                                        option = opt,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onRebootClick(opt) }
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(2.dp))
    SettingsGroupCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 58.dp)
                .clickable(role = Role.Button, onClick = onRequestResetStock)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Rounded.DeveloperBoard, contentDescription = null, tint = cs.primary, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = L("Reset tuning ke bawaan", "Reset tuning to stock"),
                    color = cs.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = L(
                        "Kembalikan parameter CPU, GPU, thermal & I/O tanpa mengubah partisi.",
                        "Restore CPU, GPU, thermal & I/O defaults without changing partitions."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 11.8.sp,
                    lineHeight = 16.sp
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

// ── Small Composable Helpers ──────────────────────────────────────────────────

@Composable
private fun SpinningRefreshIcon(
    isSpinning: Boolean,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val angle = if (isSpinning) {
        val inf = rememberInfiniteTransition(label = "flasher_refresh_spin")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "flasher_refresh_angle"
        ).value
    } else {
        0f
    }
    Icon(
        imageVector = Icons.Rounded.Refresh,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer { rotationZ = angle }
    )
}

@Composable
private fun FlasherProcessProgressCard(
    stepIndex: Int,
    stepLabel: String,
    en: Boolean,
    modifier: Modifier = Modifier
) {
    fun L(id: String, eng: String) = if (en) eng else id
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val steps = remember(en) {
        listOf(
            L("Periksa", "Check"),
            L("Cadangkan", "Backup"),
            L("Tulis", "Write"),
            L("Sinkron", "Sync"),
            L("Verifikasi", "Verify")
        )
    }
    val safeStep = stepIndex.coerceIn(1, steps.size)
    val progress = safeStep.toFloat() / steps.size.toFloat()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LynxProgressCard(
            title = L("Langkah $safeStep dari ${steps.size}", "Step $safeStep of ${steps.size}"),
            subtitle = stepLabel.ifBlank { steps[safeStep - 1] },
            progress = progress,
            accentColor = cs.primary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            steps.forEachIndexed { idx, name ->
                val stepNum = idx + 1
                val isDone = stepNum < safeStep
                val isActive = stepNum == safeStep
                val bg = when {
                    isDone -> sem.safeContainer
                    isActive -> cs.primaryContainer
                    else -> settingsControlTrackColor()
                }
                val fg = when {
                    isDone -> sem.onSafeContainer
                    isActive -> cs.onPrimaryContainer
                    else -> cs.onSurfaceVariant
                }
                Surface(shape = RoundedCornerShape(999.dp), color = bg) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isActive) {
                            LynxLivePulseDot(color = cs.primary, size = 6.dp)
                        } else if (isDone) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = sem.onSafeContainer,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = name,
                            color = fg,
                            fontSize = 10.6.sp,
                            fontWeight = if (isActive || isDone) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

private data class FlasherRebootOption(
    val mode: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val icon: ImageVector,
    val accent: Color,
    val isWarning: Boolean,
    val enabled: Boolean
)

@Composable
private fun StatusMetricTile(
    label: String,
    value: String,
    caption: String,
    tone: Color,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = settingsControlTrackColor(),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 10.8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (isLoading) {
                val inf = rememberInfiniteTransition(label = "metric_tile_skel")
                val pulse by inf.animateFloat(
                    initialValue = 0.40f,
                    targetValue = 0.80f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 800),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "metric_tile_alpha"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(14.dp)
                        .alpha(pulse)
                        .clip(RoundedCornerShape(6.dp))
                        .background(cs.surfaceContainerHighest)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.48f)
                        .height(10.dp)
                        .alpha(pulse)
                        .clip(RoundedCornerShape(5.dp))
                        .background(cs.surfaceContainerHighest.copy(alpha = 0.72f))
                )
            } else {
                Text(value, color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(caption, color = tone, fontSize = 10.8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CheckDetailRow(
    label: String,
    value: String,
    isOk: Boolean,
    isWarn: Boolean,
    hint: String
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val (bg, fg) = when {
        isOk -> sem.safeContainer to sem.onSafeContainer
        isWarn -> sem.warnContainer to sem.onWarnContainer
        else -> sem.dangerContainer to sem.onDangerContainer
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Surface(shape = RoundedCornerShape(999.dp), color = bg) {
                Text(
                    text = value,
                    color = fg,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        if (hint.isNotBlank()) {
            Text(hint, color = cs.onSurfaceVariant, fontSize = 10.8.sp, lineHeight = 14.sp)
        }
    }
}

@Composable
private fun DialogSummaryRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(end = 12.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun GuideSection(title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(body, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun RebootModeTile(
    option: FlasherRebootOption,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val border = if (option.enabled && option.isWarning) {
        BorderStroke(0.8.dp, sem.warn.copy(alpha = 0.4f))
    } else {
        null
    }
    Surface(
        onClick = onClick,
        enabled = option.enabled,
        shape = RoundedCornerShape(14.dp),
        color = settingsControlTrackColor().copy(alpha = if (option.enabled) 1f else 0.5f),
        border = border,
        modifier = modifier.heightIn(min = 90.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = option.icon,
                contentDescription = null,
                tint = if (option.enabled) option.accent else cs.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = option.title,
                color = if (option.enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.5f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = option.subtitle,
                color = cs.onSurfaceVariant.copy(alpha = if (option.enabled) 1f else 0.6f),
                fontSize = 10.8.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun RebootModeRow(
    option: FlasherRebootOption,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    Surface(
        onClick = onClick,
        enabled = option.enabled,
        shape = RoundedCornerShape(12.dp),
        color = settingsControlTrackColor().copy(alpha = if (option.enabled) 1f else 0.5f),
        border = if (option.enabled && option.isWarning) BorderStroke(0.8.dp, sem.warn.copy(alpha = 0.4f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = option.icon,
                contentDescription = null,
                tint = if (option.enabled) option.accent else cs.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    option.title,
                    color = if (option.enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.5f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    option.subtitle,
                    color = cs.onSurfaceVariant.copy(alpha = if (option.enabled) 1f else 0.6f),
                    fontSize = 11.sp
                )
            }
            if (option.enabled) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun checkMagicCompatibility(detectedFormat: String, target: PartitionTarget): Boolean {
    return when (target) {
        PartitionTarget.BOOT, PartitionTarget.INIT_BOOT, PartitionTarget.RECOVERY -> detectedFormat == "ANDROID_BOOT_IMG"
        PartitionTarget.VENDOR_BOOT -> detectedFormat == "VENDOR_BOOT_IMG"
        PartitionTarget.DTBO -> detectedFormat == "DTBO_IMG" || detectedFormat == "RAW_DTB"
    }
}

private fun humanReadableFormat(format: String, magicHeader: String, en: Boolean): String = when (format) {
    "ANYKERNEL3_ZIP" -> if (en) "Kernel archive (AnyKernel3 .zip)" else "Arsip kernel (AnyKernel3 .zip)"
    "GENERIC_ZIP" -> if (en) "Generic ZIP archive (check contents)" else "Arsip ZIP umum (periksa isinya)"
    "ANDROID_BOOT_IMG" -> if (en) "Android boot/recovery image" else "Image boot/recovery Android"
    "VENDOR_BOOT_IMG" -> if (en) "Vendor boot image" else "Image Vendor Boot"
    "DTBO_IMG" -> if (en) "Android DTBO table image" else "Image tabel DTBO Android"
    "RAW_DTB" -> if (en) "Raw FDT/DTB blob" else "Berkas DTB/FDT mentah"
    "SPARSE_IMG" -> if (en) "Android sparse image (convert to raw first)" else "Sparse image Android (harus dikonversi dulu)"
    "UNKNOWN" -> if (en) "Unrecognized or unreadable file" else "Format tidak dikenali atau rusak"
    else -> if (magicHeader.isNotBlank()) {
        if (en) "Custom header format" else "Format header khusus"
    } else {
        if (en) "Unrecognized format" else "Format tidak dikenali"
    }
}
