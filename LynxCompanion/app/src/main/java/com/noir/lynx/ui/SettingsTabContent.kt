package com.noir.lynx.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.NativeEngineStatus
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.hardware.RootCapabilityChecker
import com.noir.lynx.hardware.RootEnvironmentInfo
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class FeedbackOptionItem(
    val key: String,
    val label: String,
    val description: String
)

private enum class SettingsConfirmAction {
    RESTORE_CONFIG_BACKUP,
    RESET_CONFIG_DEFAULT
}

/**
 * SettingsTabContent — Pusat Preferensi, Ekosistem, Diagnostik & Konfigurasi Lynx.
 *
 * Dirancang modular dengan LazyColumn, kartu seragam `BgCard`, deteksi root/chipset faktual,
 * sinkronisasi tema/feedback persisten, serta dialog konfirmasi untuk aksi sensitif.
 */
@Composable
fun SettingsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    currentAccent: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var rootEnv by remember { mutableStateOf<RootEnvironmentInfo?>(null) }
    var chipsetLabel by remember { mutableStateOf("Memeriksa...") }
    var moduleVersion by remember { mutableStateOf("${BuildConfig.MODULE_VERSION_NAME} (rev ${BuildConfig.BUNDLED_LYNXD_REV})") }
    var liveDaemonStatus by remember { mutableStateOf<NativeEngineStatus?>(uiState.nativeStatus) }
    var isRestartingDaemon by remember { mutableStateOf(false) }

    var hasConfigBackup by remember { mutableStateOf(false) }
    var isConfigBusy by remember { mutableStateOf(false) }
    var feedbackBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // isError to message
    var pendingConfirm by remember { mutableStateOf<SettingsConfirmAction?>(null) }

    suspend fun refreshSettingsTelemetry() {
        val checkedRoot = RootCapabilityChecker.check()
        val nativeStat = runCatching { LynxRepository.readNativeStatus() }.getOrNull()
        val probe = withContext(Dispatchers.IO) {
            val out = Shell.cmd(
                "echo \"MOD:$(grep '^version=' /data/adb/modules/Lynx/module.prop 2>/dev/null | head -n 1 | cut -d= -f2-)\"; " +
                    "echo \"DT:$(tr -d '\\0' < /proc/device-tree/compatible 2>/dev/null | tr '[:upper:]' '[:lower:]')\"; " +
                    "echo \"BK:$([ -s /sdcard/Lynx/lynx_config_backup.json ] && echo 1 || echo 0)\""
            ).exec().out

            var mod = ""
            var dt = ""
            var bk = false
            for (line in out) {
                when {
                    line.startsWith("MOD:") -> mod = line.removePrefix("MOD:").trim()
                    line.startsWith("DT:") -> dt = line.removePrefix("DT:").trim()
                    line.startsWith("BK:") -> bk = line.removePrefix("BK:").trim() == "1"
                }
            }
            Triple(mod, dt, bk)
        }

        val resolvedSoc = uiState.socPlatformName.takeIf {
            it.isNotBlank() && !it.equals("Unknown", ignoreCase = true)
        } ?: when {
            probe.second.contains("mediatek") || probe.second.contains("mt6") || probe.second.contains("mt8") -> "MediaTek Platform"
            probe.second.contains("qcom") || probe.second.contains("qualcomm") -> "Qualcomm Snapdragon"
            probe.second.contains("exynos") || probe.second.contains("samsung") -> "Samsung Exynos"
            probe.second.contains("tensor") || probe.second.contains("google,gs") -> "Google Tensor"
            probe.second.contains("sprd") || probe.second.contains("unisoc") -> "Unisoc / Spreadtrum"
            else -> "Generic Linux / Unknown"
        }

        rootEnv = checkedRoot
        if (nativeStat != null) liveDaemonStatus = nativeStat
        chipsetLabel = resolvedSoc
        hasConfigBackup = probe.third
        if (probe.first.isNotBlank()) {
            moduleVersion = "${probe.first} (rev ${BuildConfig.BUNDLED_LYNXD_REV})"
        }
    }

    LaunchedEffect(Unit) {
        viewModel.syncHudPrefs(context)
        refreshSettingsTelemetry()
    }

    LaunchedEffect(uiState.nativeStatus, uiState.socPlatformName) {
        if (uiState.nativeStatus != null) liveDaemonStatus = uiState.nativeStatus
        if (uiState.socPlatformName.isNotBlank() && !uiState.socPlatformName.equals("Unknown", ignoreCase = true)) {
            chipsetLabel = uiState.socPlatformName
        }
    }

    val accents = remember { LynxMd3Themes }

    val feedbackOptions = remember {
        listOf(
            FeedbackOptionItem("jewel_top", "Kapsul Atas", "Indikator kapsul melayang di bagian atas layar"),
            FeedbackOptionItem("jewel_bottom", "Kapsul Bawah", "Indikator kapsul melayang di bagian bawah layar"),
            FeedbackOptionItem("system_toast", "Toast Sistem", "Notifikasi teks bawaan Android"),
            FeedbackOptionItem("status_bar", "Status Bar", "Notifikasi ringkas di bilah status tanpa pop-up"),
            FeedbackOptionItem("disabled", "Hening", "Nonaktifkan seluruh notifikasi pergantian profil")
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // ── 1. PINNED HEADER ─────────────────────────────────────────────────
        Surface(
            color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = currentAccent.copy(alpha = 0.15f),
                        border = BorderStroke(0.8.dp, currentAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = currentAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pengaturan & Preferensi",
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Tampilan, Layanan Ekosistem & Pemeliharaan",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = BorderGlass)
            }
        }

        // ── 2. SCROLLABLE BODY (LazyColumn + 135dp Dock Clearance) ───────────
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Optional Feedback Banner
            if (feedbackBanner != null) {
                item(key = "feedback_banner") {
                    val (isErr, msg) = feedbackBanner!!
                    val bannerColor = if (isErr) SemanticDanger else SemanticSafe
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = bannerColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, bannerColor.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isErr) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = bannerColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = msg,
                                color = bannerColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { feedbackBanner = null },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = com.noir.lynx.core.locale.localizedUiText("Tutup"), tint = bannerColor, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // ── A. EKOSISTEM & STATUS MESIN LYNX ─────────────────────────────
            item(key = "ecosystem_card") {
                val daemonRunning = liveDaemonStatus?.daemonRunning == true
                val daemonPid = liveDaemonStatus?.daemonPid ?: 0
                val rootText = when {
                    rootEnv == null -> "Memeriksa..."
                    rootEnv?.isRootGranted != true -> "Root Tidak Tersedia"
                    else -> rootEnv?.rootManager ?: "Root Aktif"
                }
                val selinuxVal = rootEnv?.selinuxMode ?: uiState.selinuxMode
                val isSpoofed = uiState.state.isSpoofed
                val spoofingText = if (isSpoofed) "$chipsetLabel (Spoofer Aktif)" else chipsetLabel

                SettingsSectionCard(
                    title = "Ekosistem & Mesin Lynx",
                    subtitle = "Status runtime daemon, versi modul, root & chipset asli",
                    icon = Icons.Default.Memory,
                    accent = currentAccent
                ) {
                    // Daemon Runtime Hero Row
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BgElevated,
                        border = BorderStroke(
                            0.8.dp,
                            if (daemonRunning) SemanticSafe.copy(alpha = 0.30f) else SemanticDanger.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (daemonRunning) SemanticSafe else SemanticDanger)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (daemonRunning) "Daemon lynxd Aktif" else "Daemon lynxd Tidak Berjalan",
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (daemonRunning && daemonPid > 0) {
                                        "PID $daemonPid • Profil: ${liveDaemonStatus?.activeProfile ?: uiState.state.activeProfile}"
                                    } else {
                                        "Ketuk Mulai Ulang untuk menghidupkan layanan adaptif"
                                    },
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!isRestartingDaemon) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        isRestartingDaemon = true
                                        coroutineScope.launch {
                                            val ok = withContext(Dispatchers.IO) {
                                                Shell.cmd("pkill -9 -f 'lynxd daemon' 2>/dev/null; rm -f /dev/lynxd.pid 2>/dev/null").exec()
                                                delay(250)
                                                LynxRepository.ensureDaemonRunning()
                                            }
                                            refreshSettingsTelemetry()
                                            feedbackBanner = if (ok) {
                                                false to "Daemon lynxd berhasil dimulai ulang."
                                            } else {
                                                true to "Gagal memulai ulang daemon lynxd."
                                            }
                                            isRestartingDaemon = false
                                        }
                                    }
                                },
                                enabled = !isRestartingDaemon,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.8.dp, currentAccent.copy(alpha = 0.5f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                if (isRestartingDaemon) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = currentAccent)
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = null, tint = currentAccent, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.settings_daemon_restart), color = currentAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.45f))
                    EcosystemInfoRow(label = "Versi Mesin Kernel", value = moduleVersion, valueColor = TextPrimary)
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.35f))
                    EcosystemInfoRow(label = "Lynx Companion", value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", valueColor = TextPrimary)
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.35f))
                    EcosystemInfoRow(
                        label = "Manajer Root",
                        value = rootText,
                        valueColor = if (rootEnv?.isRootGranted == true) SemanticSafe else SemanticDanger
                    )
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.35f))
                    EcosystemInfoRow(
                        label = "Arsitektur Chipset",
                        value = spoofingText,
                        valueColor = if (isSpoofed) SemanticWarn else currentAccent
                    )
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.35f))
                    EcosystemInfoRow(
                        label = "SELinux",
                        value = selinuxVal,
                        valueColor = if (selinuxVal.equals("Enforcing", ignoreCase = true)) SemanticSafe else SemanticWarn
                    )
                }
            }

            // ── B. BAHASA ANTARMUKA ──────────────────────────────────────────
            item(key = "language_card") {
                val currentLanguage = AppLocale.selected(context)
                val languages = remember {
                    listOf(
                        Triple(AppLocale.SYSTEM, "Ikuti Sistem (Default)", "Otomatis mengikuti bahasa perangkat Android"),
                        Triple(AppLocale.INDONESIAN, "Bahasa Indonesia", "Antarmuka lengkap dalam Bahasa Indonesia"),
                        Triple(AppLocale.ENGLISH, "English", "Display application interface in English")
                    )
                }

                SettingsSectionCard(
                    title = "Bahasa Antarmuka",
                    subtitle = "Preferensi bahasa otomatis memuat ulang tampilan tanpa mereset tema",
                    icon = Icons.Default.Language,
                    accent = currentAccent
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        languages.forEach { (tag, label, desc) ->
                            val isSelected = currentLanguage == tag
                            Surface(
                                onClick = {
                                    if (currentLanguage != tag) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        AppLocale.setSelected(context, tag)
                                        (context as? ComponentActivity)?.recreate()
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) currentAccent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (isSelected) 1.2.dp else 0.8.dp,
                                    if (isSelected) currentAccent else BorderSubtle
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isSelected) currentAccent.copy(alpha = 0.2f) else Color.Transparent,
                                        border = BorderStroke(1.5.dp, if (isSelected) currentAccent else BorderSubtle),
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        if (isSelected) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = currentAccent,
                                                    modifier = Modifier.size(8.dp)
                                                ) {}
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = label,
                                            color = if (isSelected) TextPrimary else TextPrimary.copy(alpha = 0.88f),
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = desc,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── C. TEMA ANTARMUKA MD3 (PERSISTEN) ────────────────────────────
            item(key = "accent_card") {
                val activeKey = uiState.selectedAccent.ifBlank { "cyan" }
                val activeItem = accents.firstOrNull { it.key == activeKey } ?: accents.first()

                SettingsSectionCard(
                    title = "Tema Antarmuka (MD3)",
                    subtitle = "${com.noir.lynx.core.locale.localizedUiText("Aktif: ${activeItem.label}")} • ${com.noir.lynx.core.locale.localizedUiText("Tersimpan permanen lintas sesi")}",
                    icon = Icons.Default.Palette,
                    accent = currentAccent
                ) {
                    AccentSwatchGrid(
                        accents = accents,
                        selectedKey = activeKey,
                        onSelect = { key ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.setAccentColor(key)
                        }
                    )
                }
            }

            // ── D. NOTIFIKASI & GAYA FEEDBACK PROFIL ─────────────────────────
            item(key = "feedback_card") {
                val activeFeedback = uiState.modeFeedbackStyle.ifBlank { "jewel_top" }
                val isOverlayStyle = activeFeedback == "jewel_top" || activeFeedback == "jewel_bottom"

                SettingsSectionCard(
                    title = "Notifikasi & Feedback Profil",
                    subtitle = "Tentukan cara Lynx memberi tahu saat profil berpindah otomatis",
                    icon = Icons.Default.NotificationsActive,
                    accent = currentAccent
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        feedbackOptions.forEach { opt ->
                            val selected = activeFeedback == opt.key
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setModeFeedbackStyle(context, opt.key)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) currentAccent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (selected) 1.2.dp else 0.8.dp,
                                    if (selected) currentAccent else BorderSubtle
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (selected) currentAccent else TextTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = opt.label,
                                            color = TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = opt.description,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (isOverlayStyle) {
                            HorizontalDivider(color = BorderGlass.copy(alpha = 0.45f))
                            LynxSwitch(
                                label = "Animasi Dual-Morph Kapsul",
                                subLabel = "Tampilkan ikon transisi profil & status singkat sekaligus",
                                checked = uiState.modeFeedbackDualMorph,
                                onCheckedChange = { enabled ->
                                    viewModel.setModeFeedbackDualMorph(context, enabled)
                                }
                            )
                        }
                    }
                }
            }

            // ── E. KONFIGURASI, DIAGNOSTIK & PEMULIHAN ───────────────────────
            item(key = "maintenance_card") {
                val exportingZip = uiState.diagnosticHubState.isExportingZip

                SettingsSectionCard(
                    title = "Konfigurasi & Diagnostik",
                    subtitle = "Ekspor log, cadangkan konfigurasi, atau reset aman ke bawaan",
                    icon = Icons.Default.Tune,
                    accent = currentAccent
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ConfigActionRow(
                            title = if (exportingZip) "Membuat Arsip Diagnostik..." else "Ekspor Paket Diagnostik (.zip)",
                            subtitle = "Kumpulkan config.json, log daemon, dmesg & logcat untuk laporan bug",
                            icon = Icons.Default.Archive,
                            accent = currentAccent,
                            isLoading = exportingZip,
                            enabled = !exportingZip && !isConfigBusy,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.exportDiagnosticZip(context)
                            }
                        )

                        ConfigActionRow(
                            title = "Salin Ringkasan Diagnostik",
                            subtitle = "Salin profil aktif, SoC, versi modul & status sistem ke papan klip",
                            icon = Icons.Default.ContentCopy,
                            accent = currentAccent,
                            enabled = !isConfigBusy,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.copyQuickDiagnosticSummary(context)
                            }
                        )

                        ConfigActionRow(
                            title = "Cadangkan Konfigurasi Lynx",
                            subtitle = "Simpan config.json & aturan per-aplikasi ke /sdcard/Lynx/",
                            icon = Icons.Default.Backup,
                            accent = currentAccent,
                            enabled = !isConfigBusy,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isConfigBusy = true
                                coroutineScope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        val res = Shell.cmd(
                                            "mkdir -p /sdcard/Lynx 2>/dev/null; " +
                                                "if [ -s /data/adb/modules/Lynx/config.json ]; then " +
                                                "cp -f /data/adb/modules/Lynx/config.json /sdcard/Lynx/lynx_config_backup.json && " +
                                                "([ -s /data/adb/lynx/app_rules.json ] && cp -f /data/adb/lynx/app_rules.json /sdcard/Lynx/lynx_app_rules_backup.json || true) && " +
                                                "echo OK; fi"
                                        ).exec().out
                                        res.any { it.trim() == "OK" }
                                    }
                                    refreshSettingsTelemetry()
                                    feedbackBanner = if (ok) {
                                        false to "Cadangan disimpan ke /sdcard/Lynx/lynx_config_backup.json"
                                    } else {
                                        true to "Gagal mencadangkan konfigurasi aktif."
                                    }
                                    isConfigBusy = false
                                }
                            }
                        )

                        if (hasConfigBackup) {
                            ConfigActionRow(
                                title = "Pulihkan Cadangan Konfigurasi",
                                subtitle = "Timpa config.json aktif dengan cadangan dari /sdcard/Lynx/",
                                icon = Icons.Default.RestorePage,
                                accent = SemanticWarn,
                                enabled = !isConfigBusy,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    pendingConfirm = SettingsConfirmAction.RESTORE_CONFIG_BACKUP
                                }
                            )
                        }

                        ConfigActionRow(
                            title = "Reset Konfigurasi Lynx ke Default",
                            subtitle = "Kembalikan semua profil, tuning & lock ke standar awal (aman tanpa ubah partisi)",
                            icon = Icons.Default.RestartAlt,
                            accent = SemanticDanger,
                            enabled = !isConfigBusy,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                pendingConfirm = SettingsConfirmAction.RESET_CONFIG_DEFAULT
                            }
                        )
                    }
                }
            }

            // ── 3. BOTTOM CLEARANCE SPACER (135DP FOR FLOATING DOCK) ────────
            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(135.dp).navigationBarsPadding())
            }
        }
    }

    // ── CONFIRMATION DIALOG FOR SENSITIVE ACTIONS ────────────────────────────
    pendingConfirm?.let { action ->
        val (title, body, confirmLabel, confirmColor) = when (action) {
            SettingsConfirmAction.RESTORE_CONFIG_BACKUP -> Quad(
                "Pulihkan Cadangan Konfigurasi?",
                "Konfigurasi Lynx aktif saat ini akan digantikan oleh berkas cadangan di /sdcard/Lynx/lynx_config_backup.json dan profil akan disinkronkan ulang.",
                "Pulihkan",
                SemanticWarn
            )
            SettingsConfirmAction.RESET_CONFIG_DEFAULT -> Quad(
                "Reset Konfigurasi ke Default?",
                "Seluruh setelan pada config.json akan diatur ulang ke standar Seimbang (Balance) yang aman. Partisi sistem dan cadangan di /sdcard/Lynx/ tidak akan dihapus.",
                "Reset Default",
                SemanticDanger
            )
        }

        AlertDialog(
            onDismissRequest = { if (!isConfigBusy) pendingConfirm = null },
            icon = {
                Icon(
                    imageVector = if (action == SettingsConfirmAction.RESET_CONFIG_DEFAULT) Icons.Default.Warning else Icons.Default.RestorePage,
                    contentDescription = null,
                    tint = confirmColor
                )
            },
            title = {
                Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Text(body, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val chosen = action
                        pendingConfirm = null
                        isConfigBusy = true
                        coroutineScope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                when (chosen) {
                                    SettingsConfirmAction.RESTORE_CONFIG_BACKUP -> {
                                        val res = Shell.cmd(
                                            "if [ -s /sdcard/Lynx/lynx_config_backup.json ]; then " +
                                                "cp -f /sdcard/Lynx/lynx_config_backup.json /data/adb/modules/Lynx/config.json && chmod 644 /data/adb/modules/Lynx/config.json && " +
                                                "([ -s /sdcard/Lynx/lynx_app_rules_backup.json ] && cp -f /sdcard/Lynx/lynx_app_rules_backup.json /data/adb/lynx/app_rules.json || true) && " +
                                                "/data/adb/modules/Lynx/system/bin/lynxd profile apply balance --silent >/dev/null 2>&1; " +
                                                "echo OK; fi"
                                        ).exec().out
                                        res.any { it.trim() == "OK" }
                                    }
                                    SettingsConfirmAction.RESET_CONFIG_DEFAULT -> {
                                        Shell.cmd("rm -f /data/adb/modules/Lynx/config.json /dev/lynx_session_hz_override /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                                        LynxRepository.readState()
                                        Shell.cmd("/data/adb/modules/Lynx/system/bin/lynxd profile apply balance --silent >/dev/null 2>&1").exec()
                                        true
                                    }
                                }
                            }
                            refreshSettingsTelemetry()
                            feedbackBanner = when {
                                !ok -> true to "Operasi gagal dijalankan."
                                chosen == SettingsConfirmAction.RESTORE_CONFIG_BACKUP -> false to "Cadangan konfigurasi berhasil dipulihkan."
                                else -> false to "Konfigurasi Lynx telah direset ke standar default (Seimbang)."
                            }
                            isConfigBusy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = confirmColor),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(confirmLabel, color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingConfirm = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = TextSecondary)
                }
            },
            containerColor = BgModalSheet,
            shape = RoundedCornerShape(22.dp)
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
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
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(BorderStroke(0.8.dp, accent.copy(alpha = 0.35f)), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun AccentSwatchGrid(
    accents: List<LynxMd3ThemeSpec>,
    selectedKey: String,
    onSelect: (String) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 260.dp) 1 else 2
        val rows = remember(accents, columns) { accents.chunked(columns) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { item ->
                        val isSelected = selectedKey == item.key
                        val itemDesc = localizedUiText("Pilih tema warna ${item.label}")
                        Surface(
                            onClick = { onSelect(item.key) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) item.primary.copy(alpha = 0.16f) else item.surfaceElevated,
                            border = BorderStroke(
                                if (isSelected) 1.2.dp else 0.8.dp,
                                if (isSelected) item.primary else BorderSubtle
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .semantics { contentDescription = itemDesc }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(modifier = Modifier.width(24.dp).height(14.dp)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = item.primary,
                                        modifier = Modifier
                                            .size(13.dp)
                                            .align(Alignment.CenterStart)
                                    ) {
                                        if (isSelected) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(9.dp)
                                                )
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .offset(x = 8.dp)
                                            .size(10.dp)
                                            .align(Alignment.CenterStart)
                                            .clip(CircleShape)
                                            .background(item.secondary)
                                            .border(BorderStroke(0.7.dp, item.surfaceCard), CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .offset(x = 15.dp)
                                            .size(9.dp)
                                            .align(Alignment.CenterStart)
                                            .clip(CircleShape)
                                            .background(item.tertiary)
                                            .border(BorderStroke(0.7.dp, item.surfaceCard), CircleShape)
                                    )
                                }
                                Text(
                                    text = item.label,
                                    color = if (isSelected) TextPrimary else TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                } else {
                    Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 14.sp
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = accent.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun EcosystemInfoRow(
    label: String,
    value: String,
    valueColor: Color = TextPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(end = 12.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
