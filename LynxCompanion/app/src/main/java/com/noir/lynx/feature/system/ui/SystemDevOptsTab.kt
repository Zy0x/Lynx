package com.noir.lynx.feature.system.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.refreshDevOptsStatus
import com.noir.lynx.ui.restoreDevOptsBaseline
import com.noir.lynx.ui.setDevOpt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun SystemDevOptsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    LaunchedEffect(uiState.devOptsState.isLoaded) {
        if (!uiState.devOptsState.isLoaded) {
            viewModel.refreshDevOptsStatus()
        }
    }

    val devOpts = uiState.devOptsState
    val caps = devOpts.capabilities
    var showStayAwakeConfirm by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── CARD 1: ANIMASI & KOMPOSISI UI ──
        LynxCard(
            title = "Animasi & Komposisi UI",
            subtitle = "Kontrol terpisah skala jendela, transisi, animator & efek blur sistem",
            icon = Icons.Default.Animation,
            accentColor = AccentCyan,
            action = {
                DevOptsStatusBadge(
                    label = if (devOpts.isLoaded) "SDK ${caps.sdkVersion}" else "PROBE",
                    color = AccentCyan
                )
            }
        ) {
            Text(
                text = "Preset Cepat Semua Skala Animasi",
                color = TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            val quickScales = listOf(0f to "Off (0x)", 0.5f to "0.5x", 1.0f to "1x", 1.5f to "1.5x")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickScales.forEach { (preset, label) ->
                    val allMatch = abs(devOpts.windowAnimationScale - preset) < 0.05f &&
                        abs(devOpts.transitionAnimationScale - preset) < 0.05f &&
                        abs(devOpts.animatorDurationScale - preset) < 0.05f
                    DevOptsChip(
                        label = label,
                        selected = allMatch,
                        accent = AccentCyan,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setDevOpt("all_animation_scales", preset.toString()) }
                    )
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 10.dp))

            ScaleSelectorRow(
                title = "Window Animation Scale",
                subtitle = "Durasi buka/tutup jendela dialog & popup",
                current = devOpts.windowAnimationScale,
                accent = AccentCyan,
                onSelect = { viewModel.setDevOpt("window_animation_scale", it.toString()) }
            )
            Spacer(modifier = Modifier.height(8.dp))
            ScaleSelectorRow(
                title = "Transition Animation Scale",
                subtitle = "Durasi perpindahan antar Activity / layar",
                current = devOpts.transitionAnimationScale,
                accent = AccentCyan,
                onSelect = { viewModel.setDevOpt("transition_animation_scale", it.toString()) }
            )
            Spacer(modifier = Modifier.height(8.dp))
            ScaleSelectorRow(
                title = "Animator Duration Scale",
                subtitle = "Kecepatan animasi komponen UI & ripple internal",
                current = devOpts.animatorDurationScale,
                accent = AccentCyan,
                onSelect = { viewModel.setDevOpt("animator_duration_scale", it.toString()) }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Mode Window Blurs Adaptif",
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (caps.supportsWindowBlurs) {
                            "Dihormati boot script (service.sh & lynxd) tanpa menimpa pilihan Anda"
                        } else {
                            "SurfaceFlinger Window Blurs membutuhkan Android 12+ (SDK 31)"
                        },
                        color = if (caps.supportsWindowBlurs) TextSecondary else AccentOrange,
                        fontSize = 10.sp
                    )
                }
                if (!caps.supportsWindowBlurs) {
                    DevOptsStatusBadge(label = "SDK 31+", color = AccentOrange)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "off" to "Matikan (Hemat)",
                    "auto" to "Auto (Game Off)",
                    "oem" to "Ikuti OEM"
                ).forEach { (mode, label) ->
                    DevOptsChip(
                        label = label,
                        selected = devOpts.blursMode == mode,
                        accent = AccentCyan,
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
            accentColor = AccentPurple
        ) {
            // Cached Apps Freezer (strictly gated by kernel cgroup freezer + SDK >= 30)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Cached Apps Freezer",
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (caps.supportsCachedAppsFreezer) {
                            "Membekukan aplikasi cached di cgroup freezer agar 0% CPU wakeups"
                        } else {
                            "Kernel cgroup freezer tidak tersedia/aktif pada perangkat ini"
                        },
                        color = if (caps.supportsCachedAppsFreezer) TextSecondary else AccentOrange,
                        fontSize = 10.sp
                    )
                }
                if (!caps.supportsCachedAppsFreezer) {
                    DevOptsStatusBadge(label = "UNSUPPORTED", color = AccentOrange)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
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
                        accent = AccentPurple,
                        enabled = caps.supportsCachedAppsFreezer,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setDevOpt("cached_apps_freezer", valKey) }
                    )
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 10.dp))

            // Dynamic Background Process Limit (Game-Only -> reverts to OEM on game exit)
            Text(
                text = "Dynamic Background Process Limit (Khusus Game)",
                color = TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Harian tetap Standar OEM. Jika diaktifkan (1–4), hanya berlaku saat game aktif lalu otomatis pulih ke batas standar OEM saat keluar game.",
                color = TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(-1 to "OEM", 1 to "Max 1", 2 to "Max 2", 3 to "Max 3", 4 to "Max 4").forEach { (limit, label) ->
                    DevOptsChip(
                        label = label,
                        selected = devOpts.gameBgProcessLimit == limit,
                        accent = AccentPurple,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.setDevOpt("game_bg_process_limit", limit.toString()) }
                    )
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 10.dp))

            if (caps.supportsPhantomGuard) {
                LynxSwitch(
                    label = "Nonaktifkan Phantom Process Guard",
                    subLabel = "Mencegah Android 12+ membunuh paksa proses latar/Termux/daemon (>32 sub-proses)",
                    checked = devOpts.disablePhantomProcs,
                    onCheckedChange = { viewModel.setDevOpt("disable_phantom_procs", if (it) "1" else "0") }
                )
            } else {
                Text(
                    text = "Phantom Process Guard hanya berlaku pada Android 12+ (SDK 31).",
                    color = AccentOrange,
                    fontSize = 10.5.sp
                )
            }
        }

        // ── CARD 3: DEBUGGING & EFISIENSI SISTEM ──
        LynxCard(
            title = "Debugging & Efisiensi Sistem",
            subtitle = "Buffer log kernel/logd, verifikasi instalasi ADB & opsi layar pengisian daya",
            icon = Icons.Default.BugReport,
            accentColor = AccentGreen
        ) {
            Text(
                text = "Logger Buffer Size (persist.logd.size)",
                color = TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Perkecil atau matikan buffer log untuk mengurangi write overhead I/O saat gaming",
                color = TextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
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
                                accent = AccentGreen,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.setDevOpt("logd_size", sz) }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 10.dp))

            LynxSwitch(
                label = "Nonaktifkan Verifier Install APK via ADB",
                subLabel = "Mempercepat instalasi APK lokal/debug via ADB tanpa jeda pemindaian Play Protect",
                checked = devOpts.adbVerifierDisabled,
                onCheckedChange = { viewModel.setDevOpt("adb_verifier_disabled", if (it) "1" else "0") }
            )

            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 10.dp))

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
            accentColor = AccentOrange,
            action = {
                DevOptsStatusBadge(
                    label = if (devOpts.baselineCaptured) "TERSIMPAN" else "STOK",
                    color = if (devOpts.baselineCaptured) AccentGreen else AccentOrange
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
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (devOpts.baselineCaptured) {
                            "Baseline OEM aktif • ${devOpts.baselineKeysCount} kunci tercatat"
                        } else {
                            "Belum ada perubahan Opsi Pengembang — snapshot otomatis dibuat sebelum edit pertama"
                        },
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (devOpts.baselineCaptured) {
                        Text(
                            text = "Waktu Snapshot: $formattedTime",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                    Text(
                        text = "Kunci yang aslinya bernilai null di ROM pabrik akan dihapus bersih (settings delete) saat pemulihan maupun saat modul di-uninstall.",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LynxActionButton(
                text = "Kembalikan Opsi Pengembang ke Bawaan OEM",
                onClick = { showRestoreConfirm = true },
                accentColor = AccentOrange,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            )
        }
    }

    if (showStayAwakeConfirm) {
        AlertDialog(
            onDismissRequest = { showStayAwakeConfirm = false },
            containerColor = BgCard,
            title = {
                Text(
                    "Aktifkan Layar Tetap Menyala?",
                    color = AccentOrange,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            },
            text = {
                Text(
                    "Fitur Stay Awake While Charging (AC/USB) menahan layar terus menyala selama terhubung ke pengisi daya. Pada panel AMOLED/OLED, tampilan statis berkepanjangan dapat memicu burn-in dan meningkatkan suhu pengisian daya.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showStayAwakeConfirm = false
                    viewModel.setDevOpt("stay_awake", "1")
                }) {
                    Text("Aktifkan", color = AccentOrange, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStayAwakeConfirm = false }) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            containerColor = BgCard,
            title = {
                Text(
                    "Pulihkan Opsi Pengembang ke OEM?",
                    color = AccentOrange,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            },
            text = {
                Text(
                    "Seluruh skala animasi, mode blur, cached apps freezer, buffer logd, batas proses game, dan pengaturan ADB akan dikembalikan persis ke nilai baseline sebelum diubah oleh Lynx.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    viewModel.restoreDevOptsBaseline()
                }) {
                    Text("Pulihkan OEM", color = AccentOrange, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ScaleSelectorRow(
    title: String,
    subtitle: String,
    current: Float,
    accent: Color,
    onSelect: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = TextSecondary, fontSize = 9.5.sp)
            }
            Text(
                text = if (abs(current) < 0.01f) "OFF" else "${current}x",
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0f to "0x (Off)", 0.25f to "0.25x", 0.5f to "0.5x", 1.0f to "1x", 1.5f to "1.5x", 2.0f to "2x")
                .chunked(3)
                .forEach { chunk ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chunk.forEach { (value, label) ->
                            DevOptsChip(
                                label = label,
                                selected = abs(current - value) < 0.05f,
                                accent = accent,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelect(value) }
                            )
                        }
                    }
                }
        }
    }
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
        color = if (selected) accent.copy(alpha = 0.20f) else BgElevated,
        border = BorderStroke(1.dp, if (selected) accent else BorderGlass)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = if (selected) accent else TextSecondary,
                fontSize = 10.5.sp,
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
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(0.8.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}
