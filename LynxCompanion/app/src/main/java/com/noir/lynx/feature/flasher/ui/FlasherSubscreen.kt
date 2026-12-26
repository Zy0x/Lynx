package com.noir.lynx.feature.flasher.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.flasher.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.resetKernelToStock
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * FlasherSubscreen — Studio Universal Kernel & Partition Image Flasher.
 * Mendukung flashing paket .ZIP (AnyKernel3) dan citra mentah partisi .IMG
 * dengan proteksi anti-brick, inspeksi ukuran fisik, dan cadangan pra-flash.
 */
@Composable
fun FlasherSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val snackbarHostState = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()

    var activeSlot by remember { mutableStateOf("") }
    var partitions by remember { mutableStateOf<List<PartitionBlockInfo>>(emptyList()) }
    var discoveredFiles by remember { mutableStateOf<List<DiscoveredFlashFile>>(emptyList()) }
    var savedBackups by remember { mutableStateOf<List<SavedBootBackup>>(emptyList()) }
    var isLoadingData by remember { mutableStateOf(true) }

    var selectedFile by remember { mutableStateOf<DiscoveredFlashFile?>(null) }
    var selectedTargetPartition by remember { mutableStateOf(PartitionTarget.BOOT) }
    var validationResult by remember { mutableStateOf<ImageValidationResult?>(null) }
    var isValidating by remember { mutableStateOf(false) }

    var autoBackupEnabled by remember { mutableStateOf(true) }
    var isFlashing by remember { mutableStateOf(false) }
    var terminalLogs by remember { mutableStateOf<List<String>>(emptyList()) }

    var showConfirmFlashDialog by remember { mutableStateOf(false) }
    var showPostFlashDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var backupToRestore by remember { mutableStateOf<SavedBootBackup?>(null) }
    var backupToDelete by remember { mutableStateOf<SavedBootBackup?>(null) }
    var showResetStockConfirm by remember { mutableStateOf(false) }

    val terminalScrollState = rememberScrollState()

    suspend fun refreshDataInternal(forceRefresh: Boolean = false) {
        isLoadingData = true
        withContext(Dispatchers.IO) {
            val slot = FlasherManager.detectActiveSlot(forceRefresh)
            val parts = FlasherManager.inspectPartitions(forceRefresh)
            val files = FlasherManager.scanDiscoveredFiles()
            val backups = FlasherManager.listBackups()
            withContext(Dispatchers.Main) {
                activeSlot = slot
                partitions = parts
                discoveredFiles = files
                savedBackups = backups
                isLoadingData = false
            }
        }
    }

    fun reloadAllData(forceRefresh: Boolean = false) {
        scope.launch {
            refreshDataInternal(forceRefresh)
        }
    }

    LaunchedEffect(Unit) {
        reloadAllData(forceRefresh = false)
    }

    LaunchedEffect(terminalLogs.size) {
        if (terminalLogs.isNotEmpty()) {
            terminalScrollState.animateScrollTo(terminalScrollState.maxValue)
        }
    }

    LaunchedEffect(selectedFile, selectedTargetPartition) {
        val f = selectedFile
        if (f != null) {
            isValidating = true
            validationResult = FlasherManager.validateTargetFile(f.path, selectedTargetPartition)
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
                    // Strict path traversal & control-char sanitization on untrusted OpenableColumns.DISPLAY_NAME
                    val safeName = rawDisplayName
                        .substringAfterLast('/')
                        .substringAfterLast('\\')
                        .replace(Regex("[\\x00-\\x1f\\x7f:*?\"<>|]"), "_")
                        .replace("..", "_")
                        .trim(' ', '.')
                        .take(120)
                        .ifBlank { "picked_file" }

                    val cacheDirCanonical = context.cacheDir.canonicalFile
                    val cacheFile = File(cacheDirCanonical, safeName).canonicalFile
                    if (cacheFile.parentFile != cacheDirCanonical) {
                        throw SecurityException("Nama berkas tidak valid.")
                    }
                    withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(cacheFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                    }

                    val ext = cacheFile.extension.lowercase()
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
                } catch (e: Exception) {
                    snackbarHostState?.showSnackbar(localizeUiText(context, "Gagal memuat berkas: ${e.message}"))
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ── 1. Hero Active Slot & Hardware Partition Inspector Card ──────────
        ActiveKernelSlotHeroCard(
            activeSlot = activeSlot,
            partitions = partitions,
            isLoading = isLoadingData,
            onRefresh = { reloadAllData(forceRefresh = true) }
        )

        // ── 2. Universal Kernel & Image Flasher Studio Card ─────────────────
        UniversalFlasherStudioCard(
            selectedFile = selectedFile,
            discoveredFiles = discoveredFiles,
            validationResult = validationResult,
            isValidating = isValidating,
            selectedTargetPartition = selectedTargetPartition,
            autoBackupEnabled = autoBackupEnabled,
            isFlashing = isFlashing,
            terminalLogs = terminalLogs,
            terminalScrollState = terminalScrollState,
            onSelectDiscoveredFile = { file ->
                selectedFile = file
                selectedTargetPartition = PartitionTarget.fromFileName(file.name)
            },
            onPickFile = {
                filePickerLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            onClearSelectedFile = {
                selectedFile = null
                validationResult = null
            },
            onSelectTargetPartition = { selectedTargetPartition = it },
            onToggleAutoBackup = { autoBackupEnabled = it },
            onRequestFlash = {
                if (validationResult?.isValid == true) {
                    showConfirmFlashDialog = true
                }
            },
            onCopyHashFeedback = {
                scope.launch {
                    snackbarHostState?.showSnackbar(localizeUiText(context, "Hash SHA-256 disalin ke papan klip"))
                }
            }
        )

        // ── 3. Vault Cadangan & Restorasi Partisi Boot ──────────────────────
        BootBackupVaultCard(
            savedBackups = savedBackups,
            isLoading = isLoadingData,
            onCreateBackup = { showBackupDialog = true },
            onRestore = { backupToRestore = it },
            onDelete = { backupToDelete = it },
            onShare = { backup ->
                try {
                    val file = File(backup.path)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/octet-stream"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Bagikan Cadangan Partisi"))
                } catch (e: Exception) {
                    scope.launch {
                        snackbarHostState?.showSnackbar(localizeUiText(context, "Gagal membagikan berkas: ${e.message}"))
                    }
                }
            }
        )

        // ── 4. Emergency & Disaster Recovery Tools ──────────────────────────
        FlasherSafetyToolsCard(
            onReboot = { mode ->
                val ok = FlasherManager.rebootDevice(mode)
                if (!ok) {
                    scope.launch {
                        snackbarHostState?.showSnackbar(localizeUiText(context, "Gagal memulai ulang ke $mode"))
                    }
                }
            },
            onRequestResetStock = { showResetStockConfirm = true }
        )

        Spacer(Modifier.height(8.dp))
    }

    // ── Dialog Konfirmasi Keamanan Pra-Flash ──────────────────────────────────
    if (showConfirmFlashDialog && selectedFile != null && validationResult != null) {
        val f = selectedFile!!
        val v = validationResult!!
        var confirmNoBackupChecked by remember(showConfirmFlashDialog, autoBackupEnabled) {
            mutableStateOf(false)
        }
        val canProceed = autoBackupEnabled || confirmNoBackupChecked

        AlertDialog(
            onDismissRequest = { showConfirmFlashDialog = false },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = SemanticWarn)
                    Text("Konfirmasi Penulisan Partisi", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Anda akan menuliskan berkas langsung ke partisi fisik. Pastikan daya baterai mencukupi.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Berkas: ${f.name}", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Target : ${v.targetPartition.title} (${v.targetNodePath})", fontSize = 11.5.sp, color = primary)
                            Text("Ukuran : ${"%.2f".format(v.fileSizeMb)} MB / Partisi ${"%.1f".format(v.targetPartitionSizeMb)} MB", fontSize = 11.5.sp, color = TextSecondary)
                            if (autoBackupEnabled) {
                                Text("Auto Pre-Flash Backup: AKTIF", fontSize = 11.sp, color = SemanticSafe, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (v.warnings.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SemanticWarn.copy(alpha = 0.12f),
                            border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Peringatan Validasi (${v.warnings.size}):", color = SemanticWarn, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                v.warnings.forEach { warning ->
                                    Text(
                                        "• $warning",
                                        color = SemanticWarn,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    if (!autoBackupEnabled) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SemanticDanger.copy(alpha = 0.12f),
                            border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .toggleable(
                                    value = confirmNoBackupChecked,
                                    role = Role.Checkbox,
                                    onValueChange = { confirmNoBackupChecked = it }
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
                                Checkbox(
                                    checked = confirmNoBackupChecked,
                                    onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = SemanticDanger,
                                        uncheckedColor = SemanticDanger
                                    )
                                )
                                Text(
                                    "Saya paham risiko flashing tanpa Auto Pre-Flash Backup.",
                                    color = SemanticDanger,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmFlashDialog = false
                        isFlashing = true
                        terminalLogs = listOf("Memulai inisialisasi flashing...")

                        scope.launch {
                            val (success, message) = if (f.isZip) {
                                FlasherManager.flashAnyKernelZip(
                                    zipPath = f.path,
                                    autoBackup = autoBackupEnabled,
                                    onLog = { line -> terminalLogs = terminalLogs + line }
                                )
                            } else {
                                FlasherManager.flashRawImage(
                                    imagePath = f.path,
                                    target = v.targetPartition,
                                    autoBackup = autoBackupEnabled,
                                    onLog = { line -> terminalLogs = terminalLogs + line }
                                )
                            }

                            isFlashing = false
                            reloadAllData()
                            if (success) {
                                showPostFlashDialog = true
                            } else {
                                Toast.makeText(context, localizeUiText(context, "Flashing gagal: $message"), Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = canProceed,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (autoBackupEnabled) primary else SemanticDanger,
                        contentColor = if (autoBackupEnabled) MaterialTheme.colorScheme.onPrimary else LocalLynxSemanticColors.current.onDanger
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tulis Partisi Sekarang", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmFlashDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = TextSecondary, fontSize = 13.sp)
                }
            },
            containerColor = BgModalSheet,
            shape = RoundedCornerShape(20.dp)
        )
    }

    // ── Dialog Pasca-Flash Sukses ─────────────────────────────────────────────
    if (showPostFlashDialog) {
        AlertDialog(
            onDismissRequest = { showPostFlashDialog = false },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SemanticSafe)
                    Text("Flashing Berhasil!", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Partisi hardware berhasil diperbarui dan disinkronkan. Reboot perangkat agar kernel atau citra baru aktif.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                showPostFlashDialog = false
                                FlasherManager.rebootDevice("system")
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Reboot ke Sistem", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                showPostFlashDialog = false
                                FlasherManager.rebootDevice("recovery")
                            },
                            border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Reboot ke Recovery", color = SemanticWarn, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showPostFlashDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup", color = TextSecondary, fontSize = 13.sp)
                }
            },
            containerColor = BgModalSheet,
            shape = RoundedCornerShape(20.dp)
        )
    }

    // ── Dialog Pemilihan Cadangan Baru ────────────────────────────────────────
    if (showBackupDialog) {
        var selectedBackupTarget by remember { mutableStateOf(PartitionTarget.BOOT) }
        var isBackingUpNow by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!isBackingUpNow) showBackupDialog = false },
            properties = DialogProperties(dismissOnClickOutside = !isBackingUpNow),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = primary)
                    Text("Buat Cadangan Partisi", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Pilih partisi fisik untuk dicadangkan sebagai .img di /sdcard/Lynx/backups/.",
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )

                    PartitionTarget.values().take(4).forEach { target ->
                        val isSel = selectedBackupTarget == target
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSel) primary.copy(alpha = 0.12f) else BgElevated,
                            border = BorderStroke(0.8.dp, if (isSel) primary else BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .selectable(
                                    selected = isSel,
                                    enabled = !isBackingUpNow,
                                    role = Role.RadioButton,
                                    onClick = { selectedBackupTarget = target }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(target.title, color = if (isSel) primary else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(target.desc, color = TextSecondary, fontSize = 11.sp)
                                }
                                if (isSel) {
                                    Icon(Icons.Default.Check, null, tint = primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    if (isBackingUpNow) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = primary, strokeWidth = 2.dp)
                            Text("Mencadangkan partisi...", color = primary, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isBackingUpNow = true
                        scope.launch {
                            val (ok, msg) = FlasherManager.createPartitionBackup(selectedBackupTarget)
                            isBackingUpNow = false
                            showBackupDialog = false
                            refreshDataInternal()
                            snackbarHostState?.showSnackbar(localizeUiText(context, msg))
                            if (!ok) Toast.makeText(context, localizeUiText(context, msg), Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !isBackingUpNow,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cadangkan Sekarang", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBackupDialog = false },
                    enabled = !isBackingUpNow,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = TextSecondary, fontSize = 13.sp)
                }
            },
            containerColor = BgModalSheet,
            shape = RoundedCornerShape(20.dp)
        )
    }

    // ── Dialog Pulihkan Cadangan (Restore) ────────────────────────────────────
    if (backupToRestore != null) {
        val b = backupToRestore!!
        LynxConfirmDialog(
            title = "Pulihkan Cadangan Partisi?",
            message = "Partisi '${b.partitionType.title}' akan ditimpa dengan cadangan '${b.name}' (${"%.1f".format(b.sizeMb)} MB • ${b.dateFormatted}).",
            confirmLabel = "Pulihkan Sekarang",
            isDestructive = true,
            icon = Icons.Default.Restore,
            onConfirm = {
                val path = b.path
                val target = b.partitionType
                backupToRestore = null
                isFlashing = true
                terminalLogs = listOf("Memulai pemulihan partisi dari cadangan...")

                scope.launch {
                    val (success, msg) = FlasherManager.restoreBackup(
                        backupPath = path,
                        target = target,
                        onLog = { line -> terminalLogs = terminalLogs + line }
                    )
                    isFlashing = false
                    reloadAllData()
                    if (success) {
                        showPostFlashDialog = true
                    } else {
                        snackbarHostState?.showSnackbar(localizeUiText(context, "Gagal memulihkan: $msg"))
                    }
                }
            },
            onDismiss = { backupToRestore = null }
        )
    }

    // ── Dialog Hapus Cadangan ────────────────────────────────────────────────
    if (backupToDelete != null) {
        val b = backupToDelete!!
        LynxConfirmDialog(
            title = "Hapus Cadangan?",
            message = "Berkas cadangan '${b.name}' (${"%.1f".format(b.sizeMb)} MB) akan dihapus permanen dari penyimpanan.",
            confirmLabel = "Hapus",
            isDestructive = true,
            icon = Icons.Default.DeleteOutline,
            onConfirm = {
                val path = b.path
                backupToDelete = null
                scope.launch {
                    val ok = FlasherManager.deleteBackup(path)
                    refreshDataInternal()
                    if (ok) {
                        snackbarHostState?.showSnackbar(localizeUiText(context, "Cadangan dihapus."))
                    }
                }
            },
            onDismiss = { backupToDelete = null }
        )
    }

    // ── Dialog Reset Kernel Stock ────────────────────────────────────────────
    if (showResetStockConfirm) {
        LynxConfirmDialog(
            title = "Reset Kernel ke Standar OEM?",
            message = "Semua parameter CPU, GPU, governor, thermal, dan I/O tuning akan dikembalikan ke konfigurasi bawaan OEM tanpa memodifikasi partisi flash.",
            confirmLabel = "Reset Aman",
            isDestructive = false,
            accentColor = SemanticSafe,
            icon = Icons.Default.Restore,
            onConfirm = {
                viewModel.resetKernelToStock()
                showResetStockConfirm = false
            },
            onDismiss = { showResetStockConfirm = false }
        )
    }
}

// ============================================================================
// 1. Hero Active Slot & Hardware Partition Inspector Card
// ============================================================================
@Composable
private fun ActiveKernelSlotHeroCard(
    activeSlot: String,
    partitions: List<PartitionBlockInfo>,
    isLoading: Boolean,
    onRefresh: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BgElevated)
                            .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Memory, null, tint = primary, modifier = Modifier.size(18.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "INSPEKTOR PARTISI HARDWARE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            letterSpacing = 0.4.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Status Slot & Tabel Blok Fisik",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = localizedUiText("Pindai Ulang"),
                        tint = primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderSubtle)
            ) {
                Text(
                    text = if (activeSlot.isNotBlank()) "SLOT ${activeSlot.replace("_", "").uppercase()} (AKTIF)" else "NON-A/B",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Shield, null, tint = SemanticSafe, modifier = Modifier.size(16.dp))
                    Text(
                        "Auto Pre-Flash Backup aktif: partisi lama dicadangkan otomatis sebelum penulisan blok.",
                        fontSize = 11.5.sp,
                        color = TextSecondary,
                        lineHeight = 16.sp
                    )
                }
            }

            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = primary, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Memindai tabel partisi kernel...", color = TextSecondary, fontSize = 12.sp)
                }
            } else if (partitions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Info, null, tint = TextSecondary, modifier = Modifier.size(16.dp).padding(top = 1.dp))
                        Text(
                            "Tidak ada blok partisi fisik A/B yang diekspos kernel (umum pada perangkat virtual/emulator atau tanpa node /dev/block/by-name).",
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    partitions.forEach { part ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgElevated,
                            border = BorderStroke(0.7.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = when (part.target) {
                                            PartitionTarget.BOOT -> Icons.Default.Bolt
                                            PartitionTarget.VENDOR_BOOT -> Icons.Default.SettingsApplications
                                            PartitionTarget.DTBO -> Icons.Default.DeviceHub
                                            else -> Icons.Default.Storage
                                        },
                                        contentDescription = null,
                                        tint = primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column {
                                        Text(part.target.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                        Text(
                                            part.nodePath,
                                            color = TextTertiary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = BgSurfaceLowest,
                                    border = BorderStroke(0.6.dp, BorderSubtle)
                                ) {
                                    Text(
                                        text = "${"%.1f".format(part.sizeMb)} MB",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextSecondary,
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
}

// ============================================================================
// 2. Universal Kernel & Image Flasher Studio Card
// ============================================================================
@Composable
private fun UniversalFlasherStudioCard(
    selectedFile: DiscoveredFlashFile?,
    discoveredFiles: List<DiscoveredFlashFile>,
    validationResult: ImageValidationResult?,
    isValidating: Boolean,
    selectedTargetPartition: PartitionTarget,
    autoBackupEnabled: Boolean,
    isFlashing: Boolean,
    terminalLogs: List<String>,
    terminalScrollState: androidx.compose.foundation.ScrollState,
    onSelectDiscoveredFile: (DiscoveredFlashFile) -> Unit,
    onPickFile: () -> Unit,
    onClearSelectedFile: () -> Unit,
    onSelectTargetPartition: (PartitionTarget) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onRequestFlash: () -> Unit,
    onCopyHashFeedback: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgElevated)
                        .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Bolt, null, tint = primary, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text("UNIVERSAL KERNEL FLASHER", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary, letterSpacing = 0.5.sp)
                    Text("AnyKernel3 (.ZIP) & Raw Image (.IMG)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
            }

            Text(
                text = "Pilih berkas .ZIP (AnyKernel3) atau .IMG untuk ditulis secara aman ke partisi boot target.",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 16.sp
            )

            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPickFile()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pilih Berkas Kernel (.ZIP / .IMG)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            if (discoveredFiles.isNotEmpty() && selectedFile == null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "BERKAS TERDETEKSI DI /SDCARD/DOWNLOAD",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextTertiary,
                        letterSpacing = 0.6.sp
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(discoveredFiles.take(8)) { f ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderSubtle),
                                modifier = Modifier
                                    .width(176.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSelectDiscoveredFile(f)
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (f.isImg) Icons.AutoMirrored.Filled.InsertDriveFile else Icons.Default.FolderZip,
                                            null,
                                            tint = primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = BgSurfaceLowest,
                                            border = BorderStroke(0.6.dp, BorderSubtle)
                                        ) {
                                            Text(
                                                text = if (f.isImg) "IMG" else "ZIP",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextSecondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = f.name,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${"%.1f".format(f.sizeMb)} MB",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedFile != null) {
                val f = selectedFile
                val v = validationResult

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgElevated,
                    border = BorderStroke(1.dp, if (v?.isValid == false) SemanticWarn.copy(alpha = 0.5f) else primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${"%.2f".format(f.sizeMb)} MB  •  ${if (f.isZip) "Paket AnyKernel3 ZIP" else "Citra Mentah Partisi IMG"}",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                            IconButton(onClick = onClearSelectedFile, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Close, localizedUiText("Batal Pilih"), tint = TextTertiary, modifier = Modifier.size(20.dp))
                            }
                        }

                        if (f.isImg) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("PILIH PARTISI TARGET PENULISAN:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextTertiary, letterSpacing = 0.5.sp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(PartitionTarget.BOOT, PartitionTarget.VENDOR_BOOT, PartitionTarget.DTBO).forEach { part ->
                                        val isSel = selectedTargetPartition == part
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else BgSurfaceLowest,
                                            border = BorderStroke(0.8.dp, if (isSel) primary else BorderSubtle),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .selectable(
                                                    selected = isSel,
                                                    role = Role.RadioButton,
                                                    onClick = { onSelectTargetPartition(part) }
                                                )
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    part.title,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSel) primary else TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isValidating) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = primary, strokeWidth = 1.5.dp)
                                Text("Memeriksa integritas berkas & ukuran partisi...", color = TextSecondary, fontSize = 11.5.sp)
                            }
                        } else if (v != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "SHA-256: ${v.sha256.take(16)}...",
                                        fontSize = 11.sp,
                                        color = TextTertiary,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            clipboardScope.launch {
                                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("sha256", v.sha256)))
                                            }
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onCopyHashFeedback()
                                        },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, null, tint = primary, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Salin Hash", fontSize = 11.5.sp, color = primary, fontWeight = FontWeight.Bold)
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        if (v.isSizeSafe) Icons.Default.CheckCircle else Icons.Default.Error,
                                        null,
                                        tint = if (v.isSizeSafe) SemanticSafe else SemanticDanger,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        if (v.isSizeSafe) "Kapasitas partisi target aman (${"%.1f".format(v.targetPartitionSizeMb)} MB)" else "Ukuran berkas melebihi kapasitas partisi!",
                                        fontSize = 11.5.sp,
                                        color = if (v.isSizeSafe) SemanticSafe else SemanticDanger
                                    )
                                }

                                if (f.isImg && v.magicHeader.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val isMagicOk = (v.targetPartition == PartitionTarget.BOOT && v.magicHeader.startsWith("ANDROID!")) ||
                                            (v.targetPartition == PartitionTarget.VENDOR_BOOT && v.magicHeader.startsWith("VNDRBOOT")) ||
                                            (v.targetPartition == PartitionTarget.DTBO)
                                        Icon(
                                            if (isMagicOk) Icons.Default.CheckCircle else Icons.Default.Warning,
                                            null,
                                            tint = if (isMagicOk) SemanticSafe else SemanticWarn,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            "Header Magic: '${v.magicHeader.take(8)}' (${if (isMagicOk) "Valid" else "Non-Standar"})",
                                            fontSize = 11.5.sp,
                                            color = if (isMagicOk) SemanticSafe else SemanticWarn
                                        )
                                    }
                                }
                            }
                        }

                        // Toggle Auto Pre-Flash Backup (LynxSwitch)
                        LynxSwitch(
                            label = "Auto Pre-Flash Backup",
                            subLabel = "Cadangkan partisi aktif otomatis sebelum penulisan",
                            checked = autoBackupEnabled,
                            onCheckedChange = onToggleAutoBackup
                        )

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onRequestFlash()
                            },
                            enabled = !isFlashing && (validationResult?.isValid == true),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            if (isFlashing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Sedang Menulis Partisi...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            } else {
                                Icon(Icons.Default.Bolt, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (f.isZip) "Flash Kernel AnyKernel3 (.ZIP)" else "Flash Citra Partisi (.IMG)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }

            if (terminalLogs.isNotEmpty() || isFlashing) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("LOG TERMINAL FLASHING REAL-TIME", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextTertiary, letterSpacing = 0.5.sp)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 220.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(12.dp)
                                .verticalScroll(terminalScrollState)
                        ) {
                            terminalLogs.forEach { logLine ->
                                Text(
                                    text = logLine,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = when {
                                        logLine.contains("BERHASIL") || logLine.contains("[OK]") -> SemanticSafe
                                        logLine.contains("ERROR") || logLine.contains("DIBATALKAN") || logLine.contains("Error:") -> SemanticDanger
                                        logLine.contains("Peringatan:") || logLine.contains("Warning:") -> SemanticWarn
                                        else -> TextSecondary
                                    },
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

// ============================================================================
// 3. Vault Cadangan & Restorasi Partisi Boot Card
// ============================================================================
@Composable
private fun BootBackupVaultCard(
    savedBackups: List<SavedBootBackup>,
    isLoading: Boolean,
    onCreateBackup: () -> Unit,
    onRestore: (SavedBootBackup) -> Unit,
    onDelete: (SavedBootBackup) -> Unit,
    onShare: (SavedBootBackup) -> Unit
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BgElevated)
                            .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Storage, null, tint = primary, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("VAULT CADANGAN & RESTORASI", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary, letterSpacing = 0.5.sp)
                        Text("Citra Boot (.IMG) Tersimpan", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle)
                ) {
                    Text(
                        text = "${savedBackups.size} Cadangan",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Cadangan disimpan di /sdcard/Lynx/backups/ dan dapat dipulihkan langsung tanpa PC.",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 16.sp
            )

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCreateBackup()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primary.copy(alpha = 0.14f),
                    contentColor = primary
                ),
                border = BorderStroke(0.9.dp, primary.copy(alpha = 0.42f)),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
            ) {
                Icon(Icons.Default.Save, null, tint = primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Buat Cadangan Partisi Baru", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = primary)
            }

            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = primary, strokeWidth = 1.5.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Memuat daftar cadangan...", color = TextSecondary, fontSize = 11.5.sp)
                }
            } else if (savedBackups.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, null, tint = TextTertiary, modifier = Modifier.size(28.dp))
                        Text("Belum ada cadangan partisi tersimpan.", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                        Text("Cadangan otomatis dibuat saat Anda melakukan flashing kernel baru.", fontSize = 11.5.sp, color = TextTertiary, textAlign = TextAlign.Center)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedBackups.forEach { b ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgElevated,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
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
                                            border = BorderStroke(0.6.dp, BorderSubtle)
                                        ) {
                                            Text(
                                                text = b.partitionType.title.uppercase(),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextSecondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }

                                        Column {
                                            Text(b.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${"%.1f".format(b.sizeMb)} MB  •  ${b.dateFormatted}", color = TextSecondary, fontSize = 11.sp)
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onDelete(b)
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, localizedUiText("Hapus"), tint = SemanticDanger, modifier = Modifier.size(20.dp))
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onRestore(b)
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = primary.copy(alpha = 0.12f),
                                            contentColor = primary
                                        ),
                                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.4f))
                                    ) {
                                        Icon(Icons.Default.Restore, null, tint = primary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Pulihkan (Restore)", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = primary)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onShare(b)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(0.8.dp, BorderSubtle)
                                    ) {
                                        Icon(Icons.Default.Share, localizedUiText("Bagikan"), tint = TextSecondary, modifier = Modifier.size(18.dp))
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

// ============================================================================
// 4. Emergency & Disaster Recovery Tools Card
// ============================================================================
private data class RebootTarget(
    val mode: String,
    val label: String,
    val hint: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val accent: Color,
    val confirmTitle: String,
    val confirmBody: String
)

@Composable
private fun FlasherSafetyToolsCard(
    onReboot: (String) -> Unit,
    onRequestResetStock: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val warnColor = SemanticWarn
    val haptic = LocalHapticFeedback.current
    var pendingTarget by remember { mutableStateOf<RebootTarget?>(null) }

    val targets = remember(primary, warnColor) {
        listOf(
            RebootTarget(
                mode = "system",
                label = "Sistem",
                hint = "Mulai ulang",
                icon = Icons.Default.Refresh,
                accent = primary,
                confirmTitle = "Mulai Ulang Perangkat?",
                confirmBody = "Perangkat akan dimulai ulang ke sistem Android. Simpan pekerjaan yang belum tersimpan terlebih dahulu."
            ),
            RebootTarget(
                mode = "recovery",
                label = "Recovery",
                hint = "TWRP / OrangeFox",
                icon = Icons.Default.Build,
                accent = warnColor,
                confirmTitle = "Masuk ke Recovery?",
                confirmBody = "Perangkat akan dimulai ulang ke mode recovery. Gunakan tombol volume dan daya untuk navigasi jika sentuh tidak aktif."
            ),
            RebootTarget(
                mode = "bootloader",
                label = "Fastboot",
                hint = "Bootloader",
                icon = Icons.Default.Usb,
                accent = primary,
                confirmTitle = "Masuk ke Fastboot?",
                confirmBody = "Perangkat akan dimulai ulang ke bootloader (fastboot). Hubungkan USB ke komputer atau tahan tombol daya untuk kembali."
            )
        )
    }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgElevated)
                        .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Security, null, tint = primary, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Pemulihan & Reboot",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Mulai ulang ke mode tertentu atau kembalikan tuning bawaan",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        lineHeight = 16.sp
                    )
                }
            }

            Text(
                "MULAI ULANG KE",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                letterSpacing = 0.8.sp
            )

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 320.dp
                if (compact) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        targets.forEach { t ->
                            RebootTargetRow(t) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                pendingTarget = t
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        targets.forEach { t ->
                            RebootTargetTile(t, Modifier.weight(1f).fillMaxHeight()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                pendingTarget = t
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderSubtle, thickness = 0.8.dp)

            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onRequestResetStock()
                },
                shape = RoundedCornerShape(14.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Restore, null, tint = primary, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Reset Tuning ke Bawaan",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            "Kembalikan CPU, GPU, thermal & I/O ke standar OEM tanpa mengubah partisi.",
                            fontSize = 11.5.sp,
                            color = TextSecondary,
                            lineHeight = 15.5.sp
                        )
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    pendingTarget?.let { t ->
        LynxConfirmDialog(
            title = t.confirmTitle,
            message = t.confirmBody,
            confirmLabel = "Mulai Ulang",
            isDestructive = t.mode != "system",
            accentColor = t.accent,
            icon = t.icon,
            onConfirm = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val targetMode = t.mode
                pendingTarget = null
                onReboot(targetMode)
            },
            onDismiss = { pendingTarget = null }
        )
    }
}

@Composable
private fun RebootTargetTile(target: RebootTarget, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, if (target.mode == "recovery") SemanticWarn.copy(alpha = 0.35f) else BorderSubtle),
        modifier = modifier.heightIn(min = 96.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (target.mode == "recovery") SemanticWarn.copy(alpha = 0.12f) else target.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(target.icon, contentDescription = null, tint = target.accent, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                target.label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                target.hint,
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun RebootTargetRow(target: RebootTarget, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, if (target.mode == "recovery") SemanticWarn.copy(alpha = 0.35f) else BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(target.icon, contentDescription = null, tint = target.accent, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                Text(target.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(target.hint, fontSize = 11.sp, color = TextSecondary)
            }
            Icon(Icons.Default.ChevronRight, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}
