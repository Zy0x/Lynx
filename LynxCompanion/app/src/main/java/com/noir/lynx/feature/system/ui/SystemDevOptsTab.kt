package com.noir.lynx.feature.system.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxDevOptsRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.controls.SafeSlider
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.restoreDevOptsBaseline
import com.noir.lynx.ui.setDevOpt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ScaleEditTarget(
    val key: String,
    val title: String,
    val subtitle: String,
    val initialValue: Float
)

internal fun formatScaleChipText(scale: Float): String {
    val roundedHundredths = (scale.coerceIn(0f, 10f) * 100.0).roundToInt()
    if (roundedHundredths == 0) return "Off (0x)"
    val whole = roundedHundredths / 100
    val frac = roundedHundredths % 100
    val num = when {
        frac == 0 -> "$whole.0"
        frac % 10 == 0 -> "$whole.${frac / 10}"
        else -> "$whole.${frac.toString().padStart(2, '0')}"
    }
    return "${num}x"
}

@Composable
fun SystemDevOptsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val devOpts = uiState.devOptsState
    val caps = devOpts.capabilities
    val primary = MaterialTheme.colorScheme.primary
    var showStayAwakeConfirm by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var editingScaleTarget by remember { mutableStateOf<ScaleEditTarget?>(null) }

    val allScalesEqual = abs(devOpts.windowAnimationScale - devOpts.transitionAnimationScale) < 0.005f &&
        abs(devOpts.windowAnimationScale - devOpts.animatorDurationScale) < 0.005f

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── CARD 1: ANIMASI & KOMPOSISI UI ──
        LynxCard(
            title = "Animasi & Komposisi UI",
            subtitle = "Preset cepat serta pengaturan skala presisi hingga 2 desimal (0.00x–10.00x)",
            icon = Icons.Default.Animation,
            accentColor = primary,
            action = {
                DevOptsStatusBadge(
                    label = if (devOpts.isLoaded) "SDK ${caps.sdkVersion}" else "Memeriksa",
                    color = null
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Preset Cepat Semua Skala",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (allScalesEqual) {
                            "Sinkron di ${formatScaleChipText(devOpts.windowAnimationScale)}"
                        } else {
                            "Konfigurasi berbeda per kanal"
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                ScaleValuePencilPill(
                    label = if (allScalesEqual) formatScaleChipText(devOpts.windowAnimationScale) else "Semua",
                    accent = primary,
                    contentDescription = localizedUiText("Ubah semua skala animasi"),
                    onClick = {
                        editingScaleTarget = ScaleEditTarget(
                            key = "all_animation_scales",
                            title = "Semua Skala Animasi (3 Kanal)",
                            subtitle = "Menerapkan nilai desimal yang sama ke Window, Transition, & Animator sekaligus.",
                            initialValue = if (allScalesEqual) devOpts.animatorDurationScale else 0.5f
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val quickScales = listOf(
                0f to "Mati (0x)",
                0.25f to "0.25x",
                0.5f to "0.5x",
                1.0f to "1.0x"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickScales.forEach { (preset, label) ->
                    val allMatch = abs(devOpts.windowAnimationScale - preset) < 0.005f &&
                        abs(devOpts.transitionAnimationScale - preset) < 0.005f &&
                        abs(devOpts.animatorDurationScale - preset) < 0.005f
                    DevOptsChip(
                        label = label,
                        selected = allMatch,
                        accent = primary,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setDevOpt("all_animation_scales", LynxDevOptsRepository.formatScaleTwoDecimals(preset)) }
                    )
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            ScalePencilRow(
                title = "Window Animation Scale",
                subtitle = "Durasi buka/tutup jendela dialog & popup",
                current = devOpts.windowAnimationScale,
                accent = primary,
                onEditClick = {
                    editingScaleTarget = ScaleEditTarget(
                        key = "window_animation_scale",
                        title = "Window Animation Scale",
                        subtitle = "Mengatur kecepatan animasi pembukaan/penutupan dialog, menu, dan popup sistem.",
                        initialValue = devOpts.windowAnimationScale
                    )
                }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.35f), modifier = Modifier.padding(vertical = 6.dp))

            ScalePencilRow(
                title = "Transition Animation Scale",
                subtitle = "Durasi perpindahan antar Activity / halaman",
                current = devOpts.transitionAnimationScale,
                accent = primary,
                onEditClick = {
                    editingScaleTarget = ScaleEditTarget(
                        key = "transition_animation_scale",
                        title = "Transition Animation Scale",
                        subtitle = "Mengatur kecepatan transisi saat berpindah aplikasi atau layar.",
                        initialValue = devOpts.transitionAnimationScale
                    )
                }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.35f), modifier = Modifier.padding(vertical = 6.dp))

            ScalePencilRow(
                title = "Animator Duration Scale",
                subtitle = "Kecepatan animasi komponen UI & ripple internal",
                current = devOpts.animatorDurationScale,
                accent = primary,
                onEditClick = {
                    editingScaleTarget = ScaleEditTarget(
                        key = "animator_duration_scale",
                        title = "Animator Duration Scale",
                        subtitle = "Mengatur durasi efek internal seperti progress spinner, transisi Compose, dan ripple.",
                        initialValue = devOpts.animatorDurationScale
                    )
                }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Mode Window Blurs Adaptif",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (caps.supportsWindowBlurs) {
                            "Dihormati skrip boot (service.sh & lynxd) tanpa menimpa pilihan Anda"
                        } else {
                            "SurfaceFlinger Window Blurs membutuhkan Android 12+ (API 31)"
                        },
                        color = if (caps.supportsWindowBlurs) TextSecondary else SemanticWarn,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                if (!caps.supportsWindowBlurs) {
                    DevOptsStatusBadge(label = "API 31+", color = SemanticWarn)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "off" to "Matikan",
                    "auto" to "Auto Game",
                    "oem" to "Ikuti OEM"
                ).forEach { (mode, label) ->
                    DevOptsChip(
                        label = label,
                        selected = devOpts.blursMode == mode,
                        accent = primary,
                        enabled = caps.supportsWindowBlurs,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setDevOpt("blurs_mode", mode) }
                    )
                }
            }
        }

        // ── CARD 2: MANAJEMEN PROSES & MEMORI ──
        LynxCard(
            title = "Manajemen Proses & Memori",
            subtitle = "Pembekuan aplikasi cached, batas proses game & penjaga proses background",
            icon = Icons.Default.Memory,
            accentColor = primary
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Cached Apps Freezer",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (caps.supportsCachedAppsFreezer) {
                            "Membekukan aplikasi cached di cgroup freezer agar 0% CPU wakeups"
                        } else {
                            "Kernel cgroup freezer tidak tersedia/aktif pada perangkat ini"
                        },
                        color = if (caps.supportsCachedAppsFreezer) TextSecondary else SemanticWarn,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                if (!caps.supportsCachedAppsFreezer) {
                    DevOptsStatusBadge(label = "Tidak Tersedia", color = SemanticWarn)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "device_default" to "Bawaan",
                    "enabled" to "Aktif",
                    "disabled" to "Nonaktif"
                ).forEach { (valKey, label) ->
                    DevOptsChip(
                        label = label,
                        selected = devOpts.cachedAppsFreezer == valKey,
                        accent = primary,
                        enabled = caps.supportsCachedAppsFreezer,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setDevOpt("cached_apps_freezer", valKey) }
                    )
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            Text(
                text = "Batas Proses Background (Khusus Game)",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Harian tetap Standar OEM. Jika dipilih (1–4), hanya aktif saat game berjalan lalu otomatis pulih ke standar OEM.",
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
            val bgLimitOptions = listOf(-1 to "OEM", 1 to "Max 1", 2 to "Max 2", 3 to "Max 3", 4 to "Max 4")
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                bgLimitOptions.chunked(3).forEach { chunk ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chunk.forEach { (limit, label) ->
                            DevOptsChip(
                                label = label,
                                selected = devOpts.gameBgProcessLimit == limit,
                                accent = primary,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.setDevOpt("game_bg_process_limit", limit.toString()) }
                            )
                        }
                        repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            if (caps.supportsPhantomGuard) {
                LynxSwitch(
                    label = "Nonaktifkan Phantom Process Guard",
                    subLabel = "Mencegah Android 12+ membunuh paksa proses latar/Termux/daemon (>32 sub-proses)",
                    checked = devOpts.disablePhantomProcs,
                    onCheckedChange = { viewModel.setDevOpt("disable_phantom_procs", if (it) "1" else "0") }
                )
            } else {
                Text(
                    text = "Phantom Process Guard hanya berlaku pada Android 12+ (API 31).",
                    color = SemanticWarn,
                    fontSize = 11.sp
                )
            }
        }

        // ── CARD 3: DEBUGGING & EFISIENSI SISTEM ──
        LynxCard(
            title = "Debugging & Efisiensi Sistem",
            subtitle = "Buffer log kernel/logd, verifikasi instalasi ADB & opsi layar saat mengisi daya",
            icon = Icons.Default.BugReport,
            accentColor = primary
        ) {
            Text(
                text = "Logger Buffer Size (persist.logd.size)",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Perkecil atau matikan buffer log untuk mengurangi beban penulisan I/O saat gaming.",
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
            val normalizedLogd = when (devOpts.logdSize.uppercase()) {
                "65536" -> "64K"
                "262144" -> "256K"
                "1048576" -> "1M"
                "4194304" -> "4M"
                "-1", "0" -> "OFF"
                else -> devOpts.logdSize
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "default" to "OEM",
                    "64K" to "64K",
                    "256K" to "256K",
                    "1M" to "1M",
                    "4M" to "4M",
                    "OFF" to "Nonaktif"
                ).chunked(3).forEach { chunk ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chunk.forEach { (sz, label) ->
                            DevOptsChip(
                                label = label,
                                selected = normalizedLogd.equals(sz, ignoreCase = true),
                                accent = primary,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.setDevOpt("logd_size", sz) }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            LynxSwitch(
                label = "Nonaktifkan Verifier Install APK via ADB",
                subLabel = "Mempercepat instalasi APK lokal via ADB tanpa jeda pemindaian Play Protect",
                checked = devOpts.adbVerifierDisabled,
                onCheckedChange = { viewModel.setDevOpt("adb_verifier_disabled", if (it) "1" else "0") }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            LynxSwitch(
                label = "Layar Tetap Menyala Saat Mengisi Daya",
                subLabel = "Peringatan OLED: Hindari membiarkan gambar statis menyala terlalu lama saat charging",
                checked = devOpts.stayAwake,
                onCheckedChange = { target ->
                    if (target) {
                        showStayAwakeConfirm = true
                    } else {
                        viewModel.setDevOpt("stay_awake", "0")
                    }
                }
            )
        }

        // ── CARD 4: SNAPSHOT & PEMULIHAN OEM ──
        LynxCard(
            title = "Snapshot & Pemulihan OEM",
            subtitle = "Cadangan kondisi awal pabrik sebelum modifikasi Opsi Pengembang",
            icon = Icons.Default.Restore,
            accentColor = primary,
            action = {
                DevOptsStatusBadge(
                    label = if (devOpts.baselineCaptured) "Tersimpan" else "Stok",
                    color = if (devOpts.baselineCaptured) SemanticSafe else null
                )
            }
        ) {
            val formattedTime = remember(devOpts.baselineTimestamp) {
                if (devOpts.baselineTimestamp > 0L) {
                    SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
                        .format(Date(devOpts.baselineTimestamp * 1000L))
                } else {
                    "-"
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.6.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (devOpts.baselineCaptured) {
                            "Baseline OEM aktif • ${devOpts.baselineKeysCount} kunci tercatat"
                        } else {
                            "Belum ada perubahan Opsi Pengembang — snapshot otomatis dibuat sebelum ubahan pertama"
                        },
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (devOpts.baselineCaptured) {
                        Text(
                            text = "Waktu Snapshot: $formattedTime",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = "Kunci yang aslinya null di ROM pabrik akan dihapus bersih saat pemulihan maupun saat modul di-uninstall.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LynxActionButton(
                text = "Kembalikan Opsi Pengembang ke Bawaan OEM",
                onClick = { showRestoreConfirm = true },
                accentColor = SemanticDanger,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            )
        }
    }

    editingScaleTarget?.let { target ->
        AnimationScaleEditorDialog(
            target = target,
            accent = primary,
            onDismiss = { editingScaleTarget = null },
            onConfirm = { newScale ->
                val formatted = LynxDevOptsRepository.formatScaleTwoDecimals(newScale)
                editingScaleTarget = null
                viewModel.setDevOpt(target.key, formatted)
            }
        )
    }

    if (showStayAwakeConfirm) {
        LynxConfirmDialog(
            title = "Aktifkan Layar Tetap Menyala?",
            message = "Fitur Stay Awake While Charging (AC/USB) menahan layar terus menyala selama terhubung ke pengisi daya. Pada panel AMOLED/OLED, tampilan statis berkepanjangan dapat memicu burn-in dan meningkatkan suhu pengisian daya.",
            confirmLabel = "Aktifkan",
            icon = Icons.Default.WarningAmber,
            accentColor = SemanticWarn,
            onConfirm = {
                showStayAwakeConfirm = false
                viewModel.setDevOpt("stay_awake", "1")
            },
            onDismiss = { showStayAwakeConfirm = false }
        )
    }

    if (showRestoreConfirm) {
        LynxConfirmDialog(
            title = "Pulihkan Opsi Pengembang ke OEM?",
            message = "Seluruh skala animasi, mode blur, cached apps freezer, buffer logd, batas proses game, dan pengaturan ADB akan dikembalikan persis ke nilai baseline sebelum diubah oleh Lynx.",
            confirmLabel = "Pulihkan OEM",
            icon = Icons.Default.Restore,
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                showRestoreConfirm = false
                viewModel.restoreDevOptsBaseline()
            },
            onDismiss = { showRestoreConfirm = false }
        )
    }
}

@Composable
private fun ScalePencilRow(
    title: String,
    subtitle: String,
    current: Float,
    accent: Color,
    onEditClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
        }
        ScaleValuePencilPill(
            label = formatScaleChipText(current),
            accent = accent,
            contentDescription = localizedUiText("Edit $title"),
            onClick = onEditClick
        )
    }
}

@Composable
private fun ScaleValuePencilPill(
    label: String,
    accent: Color,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.42f)),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false
            )
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = contentDescription,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun AnimationScaleEditorDialog(
    target: ScaleEditTarget,
    accent: Color,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var textValue by remember(target) {
        mutableStateOf(LynxDevOptsRepository.formatScaleTwoDecimals(target.initialValue))
    }
    var sliderValue by remember(target) {
        mutableFloatStateOf(target.initialValue.coerceIn(0f, 2f))
    }

    val normalized = textValue.replace(',', '.')
    val parsedFloat = normalized.toFloatOrNull()
    val decimalPartLen = normalized.substringAfter('.', "").length
    val isValid = parsedFloat != null && parsedFloat in 0f..10f && decimalPartLen <= 2

    fun setExactScale(value: Float) {
        val clamped = ((value.coerceIn(0f, 10f) * 100f).roundToInt() / 100f)
        textValue = LynxDevOptsRepository.formatScaleTwoDecimals(clamped)
        sliderValue = clamped.coerceIn(0f, 2f)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgModalSheet,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Edit, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Text(target.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = target.subtitle,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                )

                // Direct Decimal Input + Fine -0.05 / +0.05 Steppers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val cur = parsedFloat ?: target.initialValue
                            setExactScale(cur - 0.05f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text("-0.05", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedTextField(
                        value = textValue,
                        onValueChange = { raw ->
                            val clean = raw.replace(',', '.')
                            if (clean.length <= 6 && clean.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                textValue = clean
                                clean.toFloatOrNull()?.let { f ->
                                    if (f in 0f..10f) sliderValue = f.coerceIn(0f, 2f)
                                }
                            }
                        },
                        singleLine = true,
                        isError = !isValid,
                        suffix = { Text("x", color = TextSecondary, fontWeight = FontWeight.Bold) },
                        placeholder = { Text("0.50", color = TextTertiary) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (isValid && parsedFloat != null) {
                                    onConfirm(parsedFloat)
                                }
                            }
                        ),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = BgSurfaceLowest,
                            unfocusedContainerColor = BgSurfaceLowest
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val cur = parsedFloat ?: target.initialValue
                            setExactScale(cur + 0.05f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text("+0.05", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Text(
                    text = if (isValid) {
                        "Mendukung presisi 2 desimal (0.00 – 10.00x). Contoh: 0.15, 0.35, 0.75, 1.25."
                    } else {
                        "Masukkan angka desimal antara 0.00 hingga 10.00 (maksimal 2 angka di belakang koma)."
                    },
                    color = if (isValid) TextTertiary else SemanticDanger,
                    fontSize = 11.sp,
                    lineHeight = 14.sp
                )

                // Fine Slider 0.00x .. 2.00x
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Slider Halus (0.00x – 2.00x)", color = TextSecondary, fontSize = 11.sp)
                        Text(
                            text = formatScaleChipText(parsedFloat ?: sliderValue),
                            color = accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    SafeSlider(
                        value = sliderValue,
                        onValueChange = { raw ->
                            val snapped = (raw * 20f).roundToInt() / 20f
                            setExactScale(snapped)
                        },
                        valueRange = 0f..2f,
                        steps = 39,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = BgElevated
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Quick Decimal Presets (4x2 Grid)
                val presets = listOf(0f, 0.15f, 0.25f, 0.35f, 0.50f, 0.75f, 1.00f, 1.50f)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.chunked(4).forEach { chunk ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            chunk.forEach { preset ->
                                val isSel = parsedFloat != null && abs(parsedFloat - preset) < 0.005f
                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        setExactScale(preset)
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSel) accent.copy(alpha = 0.14f) else BgSurfaceLowest,
                                    border = BorderStroke(
                                        if (isSel) 1.dp else 0.6.dp,
                                        if (isSel) accent.copy(alpha = 0.55f) else BorderSubtle
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                        Text(
                                            text = if (preset == 0f) "0x" else LynxDevOptsRepository.formatScaleTwoDecimals(preset) + "x",
                                            color = if (isSel) accent else TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isValid && parsedFloat != null) {
                        onConfirm(parsedFloat)
                    }
                },
                enabled = isValid,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Terapkan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun DevOptsChip(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.42f),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else BgSurfaceLowest,
        border = BorderStroke(if (selected) 1.dp else 0.8.dp, if (selected) accent.copy(alpha = 0.50f) else BorderSubtle)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = if (selected) accent else TextSecondary,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DevOptsStatusBadge(
    label: String,
    color: Color? = null
) {
    val bgColor = color?.copy(alpha = 0.12f) ?: BgSurfaceLowest
    val borderColor = color?.copy(alpha = 0.35f) ?: BorderSubtle
    val textColor = color ?: TextSecondary
    Surface(
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(0.8.dp, borderColor)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
