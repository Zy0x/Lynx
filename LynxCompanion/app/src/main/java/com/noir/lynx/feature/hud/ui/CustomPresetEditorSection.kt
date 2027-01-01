package com.noir.lynx.feature.hud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.CustomUnlockPreset
import com.noir.lynx.data.LynxCustomPresetCodec
import com.noir.lynx.data.LynxGraphicsEngineRepository
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.BgModalSheet
import com.noir.lynx.designsystem.theme.BgSurfaceLowest
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.SemanticDanger

private fun cpTr(isEn: Boolean, id: String, en: String): String = if (isEn) en else id

internal data class CustomPresetDraft(
    val manufacturer: String = "",
    val brand: String = "",
    val model: String = "",
    val device: String = "",
    val product: String = "",
    val board: String = "",
    val hardware: String = "",
    val socManufacturer: String = "",
    val socModel: String = "",
    val fingerprint: String = "",
    val gpuVendor: String = "",
    val gpuRenderer: String = ""
) {
    fun toGpuSpec(): String = LynxCustomPresetCodec.joinGpuSpec(gpuVendor, gpuRenderer)

    fun toSavedPreset(id: String, label: String, nowMs: Long = System.currentTimeMillis()): CustomUnlockPreset =
        CustomUnlockPreset(
            id = id,
            label = LynxCustomPresetCodec.sanitizeField(label.ifBlank { model }, LynxCustomPresetCodec.MAX_LABEL_LEN),
            manufacturer = LynxCustomPresetCodec.sanitizeField(manufacturer),
            brand = LynxCustomPresetCodec.sanitizeField(brand),
            model = LynxCustomPresetCodec.sanitizeField(model),
            device = LynxCustomPresetCodec.sanitizeField(device),
            product = LynxCustomPresetCodec.sanitizeField(product),
            board = LynxCustomPresetCodec.sanitizeField(board),
            hardware = LynxCustomPresetCodec.sanitizeField(hardware),
            socManufacturer = LynxCustomPresetCodec.sanitizeField(socManufacturer),
            socModel = LynxCustomPresetCodec.sanitizeField(socModel),
            fingerprint = LynxCustomPresetCodec.sanitizeField(fingerprint, LynxCustomPresetCodec.MAX_FINGERPRINT_LEN),
            gpuVendor = LynxCustomPresetCodec.sanitizeField(gpuVendor, 32),
            gpuRenderer = LynxCustomPresetCodec.sanitizeField(gpuRenderer),
            updatedAtMs = nowMs
        )

    companion object {
        fun fromPreset(p: CustomUnlockPreset): CustomPresetDraft = CustomPresetDraft(
            manufacturer = p.manufacturer,
            brand = p.brand,
            model = p.model,
            device = p.device,
            product = p.product,
            board = p.board,
            hardware = p.hardware,
            socManufacturer = p.socManufacturer,
            socModel = p.socModel,
            fingerprint = p.fingerprint,
            gpuVendor = p.gpuVendor,
            gpuRenderer = p.gpuRenderer
        )
    }
}

@Composable
internal fun CustomPresetEditorSection(
    packageName: String,
    draft: CustomPresetDraft,
    savedPresets: List<CustomUnlockPreset>,
    isEn: Boolean,
    onDraftChange: (CustomPresetDraft) -> Unit,
    onSavePreset: (CustomUnlockPreset) -> Unit,
    onRenamePreset: (CustomUnlockPreset, String) -> Unit,
    onDeletePreset: (CustomUnlockPreset) -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    var cloneMenuOpen by remember { mutableStateOf(false) }
    var showAdvancedFields by remember { mutableStateOf(false) }
    var showSaveNameDialog by remember { mutableStateOf(false) }
    var showLibraryDialog by remember { mutableStateOf(false) }
    var showIoDialog by remember { mutableStateOf(false) }

    val builtInPresets = remember {
        LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS.filter { it.id != "none" && it.id != "custom" }
    }
    val hasHwMismatch = remember(draft.socManufacturer, draft.socModel, draft.hardware) {
        LynxCustomPresetCodec.detectHardwareSocMismatch(draft.socManufacturer, draft.socModel, draft.hardware)
    }
    val inferredSocVendor = remember(draft.socModel, draft.board, draft.hardware) {
        LynxCustomPresetCodec.inferSocManufacturer(draft.socModel, draft.board, draft.hardware)
    }
    val inferredHw = remember(draft.socManufacturer, inferredSocVendor, draft.socModel, draft.board) {
        LynxCustomPresetCodec.inferHardware(
            draft.socManufacturer.ifBlank { inferredSocVendor },
            draft.socModel,
            draft.board
        )
    }
    val fpInvalid = draft.fingerprint.isNotBlank() && !LynxCustomPresetCodec.isValidFingerprintFormat(draft.fingerprint)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Compact 2x2 utility action bar (44 dp touch targets, zero truncation on 360dp)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { cloneMenuOpen = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                ) {
                    Text(
                        text = cpTr(isEn, "Salin preset", "Clone preset"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DropdownMenu(
                    expanded = cloneMenuOpen,
                    onDismissRequest = { cloneMenuOpen = false },
                    modifier = Modifier.heightIn(max = 320.dp)
                ) {
                    if (savedPresets.isNotEmpty()) {
                        DropdownMenuItem(
                            enabled = false,
                            text = {
                                Text(
                                    cpTr(isEn, "Preset tersimpan", "Saved presets"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.primary
                                )
                            },
                            onClick = {}
                        )
                        savedPresets.forEach { sp ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(sp.label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                        Text(sp.model, fontSize = 10.5.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                },
                                onClick = {
                                    onDraftChange(CustomPresetDraft.fromPreset(sp))
                                    cloneMenuOpen = false
                                }
                            )
                        }
                        HorizontalDivider()
                    }
                    builtInPresets.forEach { bp ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(bp.label, fontSize = 12.5.sp)
                                    Text("${bp.model} · ${bp.socModel}", fontSize = 10.5.sp, color = colorScheme.onSurfaceVariant)
                                }
                            },
                            onClick = {
                                onDraftChange(CustomPresetDraft.fromPreset(LynxCustomPresetCodec.fromBuiltInPreset(bp)))
                                cloneMenuOpen = false
                            }
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = { showSaveNameDialog = true },
                enabled = draft.model.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
            ) {
                Text(
                    text = cpTr(isEn, "Simpan preset", "Save preset"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { showLibraryDialog = true },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
            ) {
                Text(
                    text = cpTr(isEn, "Pustaka (${savedPresets.size})", "Library (${savedPresets.size})"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = { showIoDialog = true },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.8f)),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
            ) {
                Text(
                    text = cpTr(isEn, "Impor / Ekspor", "Import / Export"),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Core fields (always visible)
        OutlinedTextField(
            value = draft.model,
            onValueChange = { onDraftChange(draft.copy(model = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
            label = { Text(cpTr(isEn, "Model Perangkat (wajib)", "Device Model (required)"), fontSize = 11.sp) },
            isError = draft.model.isBlank(),
            supportingText = if (draft.model.isBlank()) {
                { Text(cpTr(isEn, "Isi Model Perangkat terlebih dahulu.", "Enter a device model first."), fontSize = 10.5.sp) }
            } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft.manufacturer,
                onValueChange = { onDraftChange(draft.copy(manufacturer = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                label = { Text("Manufacturer", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = draft.brand,
                onValueChange = { onDraftChange(draft.copy(brand = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                label = { Text("Brand", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft.device,
                onValueChange = { onDraftChange(draft.copy(device = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                label = { Text("Device", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = draft.socModel,
                onValueChange = { onDraftChange(draft.copy(socModel = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                label = { Text("SoC (SM8650)", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        // Collapsible advanced v3 identity fields (keeps default custom form clean!)
        Surface(
            onClick = { showAdvancedFields = !showAdvancedFields },
            shape = RoundedCornerShape(10.dp),
            color = BgSurfaceLowest,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cpTr(isEn, "Kolom identitas lanjutan (v3)", "Advanced identity fields (v3)"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = cpTr(
                            isEn,
                            "Product, Board, Hardware, SoC Vendor, Fingerprint & GPU",
                            "Product, Board, Hardware, SoC Vendor, Fingerprint & GPU"
                        ),
                        fontSize = 10.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (showAdvancedFields) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(visible = showAdvancedFields) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draft.product,
                        onValueChange = { onDraftChange(draft.copy(product = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                        label = { Text("Product", fontSize = 11.sp) },
                        placeholder = { Text(draft.device.ifBlank { "e3qxxx" }, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = draft.board,
                        onValueChange = { onDraftChange(draft.copy(board = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                        label = { Text("Board", fontSize = 11.sp) },
                        placeholder = { Text(draft.socModel.ifBlank { "pineapple" }, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draft.hardware,
                        onValueChange = { onDraftChange(draft.copy(hardware = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                        label = { Text("Hardware", fontSize = 11.sp) },
                        placeholder = { Text(inferredHw.ifBlank { "qcom" }, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = draft.socManufacturer,
                        onValueChange = { onDraftChange(draft.copy(socManufacturer = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                        label = { Text("SoC Vendor", fontSize = 11.sp) },
                        placeholder = { Text(inferredSocVendor.ifBlank { "Qualcomm" }, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (hasHwMismatch) {
                    Text(
                        text = cpTr(
                            isEn,
                            "Peringatan: Hardware '${draft.hardware}' tidak selaras dengan vendor SoC '${draft.socManufacturer.ifBlank { inferredSocVendor }}'.",
                            "Note: Hardware '${draft.hardware}' mismatches SoC vendor '${draft.socManufacturer.ifBlank { inferredSocVendor }}'."
                        ),
                        fontSize = 11.sp,
                        lineHeight = 14.5.sp,
                        color = semantic.warn
                    )
                }
                OutlinedTextField(
                    value = draft.fingerprint,
                    onValueChange = { onDraftChange(draft.copy(fingerprint = it.take(LynxCustomPresetCodec.MAX_FINGERPRINT_LEN))) },
                    label = { Text("Fingerprint", fontSize = 11.sp) },
                    placeholder = { Text(cpTr(isEn, "Otomatis jika kosong", "Auto if blank"), fontSize = 11.sp) },
                    isError = fpInvalid,
                    supportingText = if (fpInvalid) {
                        {
                            Text(
                                cpTr(
                                    isEn,
                                    "Format umum: brand/product/device:ver/id/inc:user/release-keys",
                                    "Expected format: brand/product/device:ver/id/inc:user/release-keys"
                                ),
                                fontSize = 10.sp
                            )
                        }
                    } else null,
                    trailingIcon = if (draft.fingerprint.isNotBlank()) {
                        {
                            TextButton(
                                onClick = { onDraftChange(draft.copy(fingerprint = "")) },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) {
                                Text("Auto", fontSize = 10.5.sp)
                            }
                        }
                    } else null,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draft.gpuVendor,
                        onValueChange = { onDraftChange(draft.copy(gpuVendor = it.take(32))) },
                        label = { Text("GPU Vendor", fontSize = 11.sp) },
                        placeholder = { Text("ARM / Qualcomm", fontSize = 10.5.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(0.85f)
                    )
                    OutlinedTextField(
                        value = draft.gpuRenderer,
                        onValueChange = { onDraftChange(draft.copy(gpuRenderer = it.take(LynxCustomPresetCodec.MAX_FIELD_LEN))) },
                        label = { Text("GPU Renderer", fontSize = 11.sp) },
                        placeholder = { Text("Immortalis-G925", fontSize = 10.5.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1.15f)
                    )
                }
                Text(
                    text = cpTr(
                        isEn,
                        "Aman: ro.hardware.egl & versi Android SDK sengaja dikunci agar HAL GPU dan game tidak crash.",
                        "Safe: ro.hardware.egl & Android SDK version are intentionally locked to prevent GPU HAL and game crashes."
                    ),
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showSaveNameDialog) {
        SaveCustomPresetNameDialog(
            initialName = draft.model,
            isRename = false,
            isEn = isEn,
            onDismiss = { showSaveNameDialog = false },
            onConfirm = { label ->
                val newPreset = draft.toSavedPreset(id = "usr_${System.currentTimeMillis()}", label = label)
                onSavePreset(newPreset)
                showSaveNameDialog = false
                Toast.makeText(
                    context,
                    cpTr(isEn, "Preset '${newPreset.label}' disimpan", "Saved '${newPreset.label}'"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showLibraryDialog) {
        CustomPresetLibraryDialog(
            presets = savedPresets,
            isEn = isEn,
            onDismiss = { showLibraryDialog = false },
            onApply = { preset ->
                onDraftChange(CustomPresetDraft.fromPreset(preset))
                showLibraryDialog = false
            },
            onRename = onRenamePreset,
            onDelete = onDeletePreset
        )
    }

    if (showIoDialog) {
        CustomPresetIoDialog(
            packageName = packageName,
            currentDraft = draft,
            isEn = isEn,
            onDismiss = { showIoDialog = false },
            onApplyImported = { imported ->
                onDraftChange(CustomPresetDraft.fromPreset(imported))
                showIoDialog = false
                Toast.makeText(
                    context,
                    cpTr(isEn, "Profil '${imported.model}' diterapkan", "Applied '${imported.model}'"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
}

@Composable
private fun SaveCustomPresetNameDialog(
    initialName: String,
    isRename: Boolean,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName.take(LynxCustomPresetCodec.MAX_LABEL_LEN)) }
    val cleanName = LynxCustomPresetCodec.sanitizeField(name, LynxCustomPresetCodec.MAX_LABEL_LEN)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = BgModalSheet,
        title = {
            Text(
                text = if (isRename) cpTr(isEn, "Ubah nama preset", "Rename preset")
                else cpTr(isEn, "Simpan ke Pustaka", "Save to Library"),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(LynxCustomPresetCodec.MAX_LABEL_LEN) },
                label = { Text(cpTr(isEn, "Nama preset", "Preset name"), fontSize = 11.5.sp) },
                placeholder = { Text("S24U Korea", fontSize = 12.sp) },
                singleLine = true,
                isError = cleanName.isBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                enabled = cleanName.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                onClick = { onConfirm(cleanName) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(cpTr(isEn, "Simpan", "Save"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(cpTr(isEn, "Batal", "Cancel"))
            }
        }
    )
}

@Composable
private fun CustomPresetLibraryDialog(
    presets: List<CustomUnlockPreset>,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onApply: (CustomUnlockPreset) -> Unit,
    onRename: (CustomUnlockPreset, String) -> Unit,
    onDelete: (CustomUnlockPreset) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var renameTarget by remember { mutableStateOf<CustomUnlockPreset?>(null) }
    var deleteTarget by remember { mutableStateOf<CustomUnlockPreset?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = BgModalSheet,
        title = {
            Text(
                text = cpTr(isEn, "Pustaka Preset Kustom", "Custom Preset Library"),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (presets.isEmpty()) {
                    Text(
                        text = cpTr(
                            isEn,
                            "Belum ada preset tersimpan. Isi profil kustom lalu ketuk Simpan preset agar bisa dipakai ulang lintas game.",
                            "No saved presets yet. Fill a custom profile and tap Save preset to reuse it across games."
                        ),
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(BgSurfaceLowest)
                    ) {
                        presets.forEachIndexed { idx, preset ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    thickness = 0.7.dp
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = preset.label,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sub = listOf(preset.model, preset.socModel, preset.hardware)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · ")
                                        Text(
                                            text = sub.ifBlank { preset.brand },
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { renameTarget = preset },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = cpTr(isEn, "Ubah nama", "Rename"),
                                                tint = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { deleteTarget = preset },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = cpTr(isEn, "Hapus", "Delete"),
                                                tint = SemanticDanger,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onApply(preset) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                                ) {
                                    Text(
                                        text = cpTr(isEn, "Pakai preset ini", "Use this preset"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(cpTr(isEn, "Tutup", "Close"), fontWeight = FontWeight.SemiBold)
            }
        }
    )

    renameTarget?.let { target ->
        SaveCustomPresetNameDialog(
            initialName = target.label,
            isRename = true,
            isEn = isEn,
            onDismiss = { renameTarget = null },
            onConfirm = { nextName ->
                onRename(target, nextName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        LynxConfirmDialog(
            title = cpTr(isEn, "Hapus preset '${target.label}'?", "Delete '${target.label}'?"),
            message = cpTr(
                isEn,
                "Game yang sudah memakai konfigurasi ini tidak akan berubah; hanya template di pustaka yang dihapus.",
                "Games already using this config remain unchanged; only the library template is deleted."
            ),
            confirmLabel = cpTr(isEn, "Hapus", "Delete"),
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                onDelete(target)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun CustomPresetIoDialog(
    packageName: String,
    currentDraft: CustomPresetDraft,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onApplyImported: (CustomUnlockPreset) -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    var activeTab by remember { mutableStateOf("import") }
    var importText by remember { mutableStateOf("") }
    var exportFormat by remember { mutableStateOf("json") }

    val importResult = remember(importText) {
        if (importText.isBlank()) null else LynxCustomPresetCodec.parseImportedPayload(importText)
    }
    val exportPayload = remember(currentDraft, exportFormat, packageName) {
        val preset = currentDraft.toSavedPreset(id = "export", label = currentDraft.model.ifBlank { "Custom" })
        if (exportFormat == "json") {
            LynxCustomPresetCodec.exportAsJson(preset)
        } else {
            LynxCustomPresetCodec.exportAsConfLine(preset, packageName)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = BgModalSheet,
        title = {
            Text(
                text = cpTr(isEn, "Impor / Ekspor Preset", "Import / Export Preset"),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UnlockerSegmentedBar(
                    options = listOf(
                        "import" to cpTr(isEn, "Impor", "Import"),
                        "export" to cpTr(isEn, "Ekspor", "Export")
                    ),
                    selected = activeTab,
                    onSelect = { activeTab = it },
                    minHeight = 44.dp
                )

                if (activeTab == "import") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = cpTr(isEn, "Tempel JSON atau baris v3", "Paste JSON or v3 line"),
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                importText = pasted.take(LynxCustomPresetCodec.MAX_IMPORT_BYTES)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(cpTr(isEn, "Tempel", "Paste"), fontSize = 11.5.sp)
                        }
                    }

                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it.take(LynxCustomPresetCodec.MAX_IMPORT_BYTES) },
                        placeholder = {
                            Text(
                                """{"model":"SM-S928N","brand":"samsung"}""",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        },
                        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    when (importResult) {
                        is LynxCustomPresetCodec.ImportResult.Error -> {
                            Text(
                                text = cpTr(isEn, importResult.messageId, importResult.messageEn),
                                fontSize = 11.5.sp,
                                color = SemanticDanger
                            )
                        }
                        is LynxCustomPresetCodec.ImportResult.Success -> {
                            val p = importResult.preset
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BgSurfaceLowest)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = cpTr(isEn, "Pratinjau tervalidasi", "Validated preview"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = semantic.safe
                                )
                                Text("Model: ${p.model}", fontSize = 11.sp, color = colorScheme.onSurface)
                                val sub = listOfNotNull(
                                    p.brand.takeIf { it.isNotBlank() }?.let { "Brand: $it" },
                                    p.device.takeIf { it.isNotBlank() }?.let { "Device: $it" },
                                    p.product.takeIf { it.isNotBlank() }?.let { "Product: $it" },
                                    p.socModel.takeIf { it.isNotBlank() }?.let { "SoC: $it" },
                                    p.hardware.takeIf { it.isNotBlank() }?.let { "HW: $it" },
                                    p.gpuRenderer.takeIf { it.isNotBlank() }?.let { "GPU: $it" }
                                ).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, fontSize = 10.5.sp, color = colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        null -> {
                            Text(
                                text = cpTr(
                                    isEn,
                                    "Aman: maksimal 4 KB, karakter kontrol disanitasi, paket game aktif tidak ditimpa.",
                                    "Safe: max 4 KB, control characters sanitized, active game package is never overwritten."
                                ),
                                fontSize = 10.5.sp,
                                lineHeight = 14.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    UnlockerSegmentedBar(
                        options = listOf(
                            "json" to "JSON",
                            "v3" to cpTr(isEn, "Baris v3", "v3 line")
                        ),
                        selected = exportFormat,
                        onSelect = { exportFormat = it },
                        minHeight = 44.dp
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgSurfaceLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (currentDraft.model.isBlank()) {
                                cpTr(isEn, "Isi Model Perangkat terlebih dahulu.", "Enter a device model first.")
                            } else {
                                exportPayload
                            },
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 14.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    OutlinedButton(
                        enabled = currentDraft.model.isNotBlank(),
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Lynx Custom Preset", exportPayload))
                            Toast.makeText(
                                context,
                                cpTr(isEn, "Disalin ke clipboard", "Copied to clipboard"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(cpTr(isEn, "Salin", "Copy"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {
            if (activeTab == "import") {
                val ok = importResult is LynxCustomPresetCodec.ImportResult.Success
                Button(
                    enabled = ok,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        if (importResult is LynxCustomPresetCodec.ImportResult.Success) {
                            onApplyImported(importResult.preset)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(cpTr(isEn, "Terapkan", "Apply"), fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(cpTr(isEn, "Tutup", "Close"), fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            if (activeTab == "import") {
                TextButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(cpTr(isEn, "Batal", "Cancel"))
                }
            }
        }
    )
}
