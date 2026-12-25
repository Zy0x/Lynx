package com.noir.lynx.feature.system.ui

import android.content.ClipData
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSwitch
import androidx.compose.ui.text.style.TextOverflow

private val SHELL_SNIPPETS = listOf(
    "Drop Caches" to "sync\necho 3 > /proc/sys/vm/drop_caches",
    "FSTRIM" to "fstrim -v /data\nfstrim -v /cache 2>/dev/null",
    "RAM Compaction" to "echo 1 > /proc/sys/vm/compact_memory 2>/dev/null",
    "TCP FastOpen" to "echo 3 > /proc/sys/net/ipv4/tcp_fastopen",
    "Schedstats Mati" to "echo 0 > /proc/sys/kernel/sched_schedstats",
    "Silent Printk" to "echo '0 0 0 0' > /proc/sys/kernel/printk"
)

@Composable
fun CustomScriptManagerCard(
    scripts: List<CustomScriptItem>,
    onExecute: (CustomScriptItem) -> Unit,
    onSave: (CustomScriptItem) -> Unit,
    onDelete: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primary

    var showAddDialog by remember { mutableStateOf(false) }
    var editingScript by remember { mutableStateOf<CustomScriptItem?>(null) }
    var scriptToDelete by remember { mutableStateOf<CustomScriptItem?>(null) }

    // State untuk form input (Tambah/Edit)
    var formName by remember { mutableStateOf("") }
    var formScript by remember { mutableStateOf("") }
    var formRunOnBoot by remember { mutableStateOf(false) }
    var scriptToExecute by remember { mutableStateOf<CustomScriptItem?>(null) }

    // Dialog Tambah Skrip
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = BgModalSheet,
            title = {
                Text(
                    text = "Tambah Skrip Shell Root Baru",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                ) {
                    Text(
                        text = "Skrip akan dieksekusi dengan hak akses root (su). Perintah dapat dijalankan otomatis saat boot selesai.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    OutlinedTextField(
                        value = formName,
                        onValueChange = { formName = it },
                        label = { Text("Nama / Label Skrip", fontSize = 11.5.sp) },
                        placeholder = { Text("Contoh: Optimasi Cache I/O", fontSize = 11.sp, color = TextTertiary) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = primary,
                            unfocusedBorderColor = BorderGlass,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    // Template Snippet Chips
                    Text(
                        text = "Sisipkan Pola Cepat (Snippet):",
                        color = TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SHELL_SNIPPETS.chunked(2).forEach { chunk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                chunk.forEach { (label, code) ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = primary.copy(alpha = 0.12f),
                                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.30f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                        onClick = {
                                            formScript = if (formScript.isBlank()) code else "$formScript\n$code"
                                        }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                        ) {
                                            Text(
                                                text = "+ $label",
                                                color = primary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (chunk.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = formScript,
                        onValueChange = { formScript = it },
                        label = { Text("Perintah Shell (Bash/Sh Root)", fontSize = 11.5.sp) },
                        placeholder = { Text("# Masukkan kode perintah shell di sini\n...", fontSize = 11.sp, color = TextTertiary) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .padding(bottom = 8.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = TextPrimary
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = primary,
                            unfocusedBorderColor = BorderGlass,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgElevated,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LynxSwitch(
                            label = "Jalankan Otomatis Saat Boot",
                            subLabel = "Eksekusi setelah sistem selesai boot via service.sh",
                            checked = formRunOnBoot,
                            onCheckedChange = { formRunOnBoot = it },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (formName.isNotBlank() && formScript.isNotBlank()) {
                            onSave(
                                CustomScriptItem(
                                    id = System.currentTimeMillis().toString(),
                                    name = formName.trim(),
                                    script = formScript.trim(),
                                    runOnBoot = formRunOnBoot
                                )
                            )
                            formName = ""
                            formScript = ""
                            formRunOnBoot = false
                            showAddDialog = false
                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Skrip berhasil ditambahkan"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Simpan Skrip", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }

    // Dialog Edit Skrip
    editingScript?.let { currentEdit ->
        AlertDialog(
            onDismissRequest = { editingScript = null },
            containerColor = BgModalSheet,
            title = {
                Text(
                    text = "Edit Skrip Shell",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                ) {
                    OutlinedTextField(
                        value = formName,
                        onValueChange = { formName = it },
                        label = { Text("Nama / Label Skrip", fontSize = 11.5.sp) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = primary,
                            unfocusedBorderColor = BorderGlass,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    // Template Snippet Chips
                    Text(
                        text = "Sisipkan Pola Cepat (Snippet):",
                        color = TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SHELL_SNIPPETS.chunked(2).forEach { chunk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                chunk.forEach { (label, code) ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = primary.copy(alpha = 0.12f),
                                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.30f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                        onClick = {
                                            formScript = if (formScript.isBlank()) code else "$formScript\n$code"
                                        }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                        ) {
                                            Text(
                                                text = "+ $label",
                                                color = primary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (chunk.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    OutlinedTextField(
                        value = formScript,
                        onValueChange = { formScript = it },
                        label = { Text("Perintah Shell (Bash/Sh Root)", fontSize = 11.5.sp) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .padding(bottom = 8.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = TextPrimary
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = primary,
                            unfocusedBorderColor = BorderGlass,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgElevated,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LynxSwitch(
                            label = "Jalankan Otomatis Saat Boot",
                            subLabel = "Eksekusi setelah sistem selesai boot",
                            checked = formRunOnBoot,
                            onCheckedChange = { formRunOnBoot = it },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (formName.isNotBlank() && formScript.isNotBlank()) {
                            onSave(
                                currentEdit.copy(
                                    name = formName.trim(),
                                    script = formScript.trim(),
                                    runOnBoot = formRunOnBoot
                                )
                            )
                            editingScript = null
                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Perubahan skrip disimpan"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Perbarui Skrip", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingScript = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }

    // Modal Konfirmasi Hapus
    scriptToDelete?.let { target ->
        LynxConfirmDialog(
            title = "Hapus Skrip Shell?",
            message = "Apakah Anda yakin ingin menghapus skrip '${target.name}'? Tindakan ini tidak dapat dibatalkan.",
            confirmLabel = "Hapus",
            icon = Icons.Default.Delete,
            isDestructive = true,
            onConfirm = {
                onDelete(target.id)
                scriptToDelete = null
                Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Skrip dihapus"), Toast.LENGTH_SHORT).show()
            },
            onDismiss = { scriptToDelete = null }
        )
    }

    // Modal Konfirmasi Eksekusi Skrip Root
    scriptToExecute?.let { target ->
        LynxConfirmDialog(
            title = "Jalankan Skrip Root?",
            message = "Skrip '${target.name}' akan dieksekusi dengan akses root (su):\n\n${target.script.take(180)}${if (target.script.length > 180) "..." else ""}",
            confirmLabel = "Jalankan Sekarang",
            icon = Icons.Default.PlayArrow,
            accentColor = primary,
            onConfirm = {
                scriptToExecute = null
                onExecute(target)
            },
            onDismiss = { scriptToExecute = null }
        )
    }

    // Card Utama
    LynxCard(
        title = "Pengelola Skrip Shell & Boot",
        subtitle = "Pustaka skrip kernel & otomatisasi saat boot (${scripts.size} skrip)",
        icon = Icons.Default.Terminal,
        accentColor = primary,
        action = {
            Surface(
                onClick = {
                    formName = ""
                    formScript = ""
                    formRunOnBoot = false
                    showAddDialog = true
                },
                shape = CircleShape,
                color = primary.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Add, null, tint = primary, modifier = Modifier.size(16.dp))
                    Text("Tambah", color = primary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (scripts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Code, null, tint = TextTertiary, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Belum ada skrip kustom tersimpan",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }

            scripts.forEach { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                Text(
                                    text = localizedUiText(item.name),
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (item.runOnBoot) {
                                        Surface(
                                            shape = CircleShape,
                                            color = primary.copy(alpha = 0.12f),
                                            border = BorderStroke(0.6.dp, primary.copy(alpha = 0.30f))
                                        ) {
                                            Text(
                                                text = "Auto Boot",
                                                color = primary,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${item.script.lines().size} baris perintah",
                                        color = TextTertiary,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            // Action buttons: Run, Edit, Delete (minimum touch targets >= 48dp)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { scriptToExecute = item },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Jalankan Skrip"),
                                        tint = primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                // Edit Button
                                IconButton(
                                    onClick = {
                                        formName = item.name
                                        formScript = item.script
                                        formRunOnBoot = item.runOnBoot
                                        editingScript = item
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Edit Skrip"),
                                        tint = TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                // Delete Button
                                IconButton(
                                    onClick = { scriptToDelete = item },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Hapus Skrip"),
                                        tint = SemanticDanger.copy(alpha = 0.85f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        // Preview Script Snippet
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.6.dp, BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = item.script.take(160) + if (item.script.length > 160) "..." else "",
                                color = TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }

                        // Status Eksekusi Terakhir
                        if (item.lastOutput.isNotBlank() || item.lastErrorOutput.isNotBlank() || item.lastRunFailure.isNotBlank() || item.lastDurationMs > 0L) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.8.dp, if (item.lastExitCode == 0) SemanticSafe.copy(alpha = 0.25f) else SemanticWarn.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    // Status Header Bar
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = if (item.lastExitCode == 0) SemanticSafe.copy(alpha = 0.14f) else SemanticWarn.copy(alpha = 0.14f),
                                                border = BorderStroke(0.6.dp, if (item.lastExitCode == 0) SemanticSafe.copy(alpha = 0.35f) else SemanticWarn.copy(alpha = 0.35f))
                                            ) {
                                                Text(
                                                    text = if (item.lastExitCode == 0) "✓ Sukses (Exit: 0)" else "✗ Gagal (Exit: ${item.lastExitCode ?: -1})",
                                                    color = if (item.lastExitCode == 0) SemanticSafe else SemanticWarn,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }

                                            if (item.lastDurationMs > 0L) {
                                                Text(
                                                    text = "${item.lastDurationMs}ms",
                                                    color = TextTertiary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }

                                        // Salin Output Button
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = BgElevated,
                                            border = BorderStroke(0.6.dp, BorderSubtle),
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            onClick = {
                                                val combined = buildString {
                                                    if (item.lastOutput.isNotBlank()) append(item.lastOutput)
                                                    if (item.lastErrorOutput.isNotBlank()) append("\n[STDERR]\n").append(item.lastErrorOutput)
                                                }
                                                clipboardScope.launch {
                                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("script_output", combined)))
                                                }
                                                Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Output skrip disalin ke papan klip"), Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(Icons.Default.ContentCopy, null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                                                Text("Salin", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }

                                    if (item.lastOutput.isNotBlank()) {
                                        Text(
                                            text = item.lastOutput,
                                            color = if (item.lastExitCode == 0) primary else SemanticWarn,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp
                                        )
                                    }

                                    if (item.lastErrorOutput.isNotBlank()) {
                                        Text(
                                            text = "[STDERR]: ${item.lastErrorOutput}",
                                            color = SemanticWarn,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp
                                        )
                                    }

                                    if (item.lastRunFailure.isNotBlank()) {
                                        Text(
                                            text = "Gagal Eksekusi: ${item.lastRunFailure}",
                                            color = SemanticDanger,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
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
