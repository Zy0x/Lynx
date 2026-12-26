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
import androidx.compose.ui.graphics.luminance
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
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.NativeEngineStatus
import com.noir.lynx.designsystem.controls.CustomSeedColorDialog
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.hardware.RootCapabilityChecker
import com.noir.lynx.hardware.RootEnvironmentInfo
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    val isDark = LocalLynxThemeDark.current
    val activePalette = LocalLynxPalette.current
    var showCustomSeedDialog by remember { mutableStateOf(false) }

    if (showCustomSeedDialog) {
        CustomSeedColorDialog(
            initialHex = uiState.customSeedHex,
            onApplySeed = { hex ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.setCustomSeedHex(hex)
                showCustomSeedDialog = false
            },
            onDismiss = { showCustomSeedDialog = false }
        )
    }

    val accents = remember { LynxMd3Palettes }

    val feedbackOptions = com.noir.lynx.data.ModeFeedbackCatalog.options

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
                                val isStandaloneDaemon = liveDaemonStatus?.modifier.equals("Standalone", ignoreCase = true) ||
                                    liveDaemonStatus?.statusText.equals("standalone", ignoreCase = true)
                                Text(
                                    text = when {
                                        daemonRunning && isStandaloneDaemon -> "Daemon lynxd Aktif (Standalone)"
                                        daemonRunning -> "Daemon lynxd Aktif"
                                        else -> "Daemon lynxd Tidak Berjalan"
                                    },
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (daemonRunning && daemonPid > 0) {
                                        "PID $daemonPid • Profil: ${AppLocale.profileBadgeLabel(context, liveDaemonStatus?.activeProfile ?: uiState.state.activeProfile)}"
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
                                                Shell.cmd(
                                                    "dpid=\$(cat /dev/lynxd.pid 2>/dev/null | tr -dc '0-9'); " +
                                                        "if [ -n \"\$dpid\" ]; then kill -TERM \"\$dpid\" 2>/dev/null || true; sleep 0.2 2>/dev/null || sleep 1; kill -0 \"\$dpid\" 2>/dev/null && kill -KILL \"\$dpid\" 2>/dev/null || true; fi; " +
                                                        "pkill -TERM -f '/lynxd daemon' 2>/dev/null || true; " +
                                                        "rm -f /dev/lynxd.pid 2>/dev/null"
                                                ).exec()
                                                delay(250)
                                                LynxRepository.ensureDaemonRunning(forceVerify = true)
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
                                        AppLocale.notifyLocaleChanged(context, tag)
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

            // ── C. MODE TAMPILAN (SYSTEM / LIGHT / DARK) ─────────────────────
            item(key = "theme_mode_card") {
                val activeMode = uiState.themeMode.ifBlank { "system" }
                val modeOptions = remember {
                    listOf(
                        Triple("system", "Ikuti Sistem", "Otomatis menyesuaikan tema terang atau gelap perangkat"),
                        Triple("light", "Mode Terang (Light)", "Permukaan cerah lembut dengan kontras MD3"),
                        Triple("dark", "Mode Gelap (Dark)", "Permukaan gelap bersemu warna tema yang nyaman di mata")
                    )
                }

                SettingsSectionCard(
                    title = "Mode Tampilan",
                    subtitle = "Pilih mode terang, gelap, atau ikuti sistem",
                    icon = if (isDark) Icons.Default.DarkMode else Icons.Default.LightMode,
                    accent = currentAccent
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        modeOptions.forEach { (modeKey, modeLabel, modeDesc) ->
                            val selected = activeMode == modeKey
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setThemeMode(modeKey)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (selected) 1.2.dp else 0.8.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else BorderSubtle
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 54.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = when (modeKey) {
                                            "light" -> Icons.Default.LightMode
                                            "dark" -> Icons.Default.DarkMode
                                            else -> Icons.Default.BrightnessAuto
                                        },
                                        contentDescription = null,
                                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else currentAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = modeLabel,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = modeDesc,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f) else TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── C1. SKALA TAMPILAN & INDEPENDENSI DPI ────────────────────────
            item(key = "display_scale_card") {
                LynxDisplayScale.ensureLoaded(context)
                val activeScaleMode by LynxDisplayScale.modeFlow.collectAsState()
                val scaleTitle = androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_title)
                val scaleSubtitle = androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_subtitle)
                val scaleOptions = listOf(
                    Triple(
                        LynxDisplayScale.MODE_STABILIZED,
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_stabilized),
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_stabilized_desc)
                    ),
                    Triple(
                        LynxDisplayScale.MODE_COMPACT,
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_compact),
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_compact_desc)
                    ),
                    Triple(
                        LynxDisplayScale.MODE_LARGE,
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_large),
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_large_desc)
                    ),
                    Triple(
                        LynxDisplayScale.MODE_SYSTEM,
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_system),
                        androidx.compose.ui.res.stringResource(com.noir.lynx.R.string.display_scale_system_desc)
                    )
                )

                SettingsSectionCard(
                    title = scaleTitle,
                    subtitle = scaleSubtitle,
                    icon = Icons.Default.AspectRatio,
                    accent = currentAccent
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        scaleOptions.forEach { (scaleKey, scaleLabel, scaleDesc) ->
                            val selected = activeScaleMode == scaleKey
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    LynxDisplayScale.setMode(context, scaleKey)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (selected) 1.2.dp else 0.8.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else BorderSubtle
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = when (scaleKey) {
                                            LynxDisplayScale.MODE_COMPACT -> Icons.Default.ZoomInMap
                                            LynxDisplayScale.MODE_LARGE -> Icons.Default.ZoomOutMap
                                            LynxDisplayScale.MODE_SYSTEM -> Icons.Default.SettingsOverscan
                                            else -> Icons.Default.AspectRatio
                                        },
                                        contentDescription = null,
                                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else currentAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = scaleLabel,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = scaleDesc,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f) else TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── C2. TEMA ANTARMUKA MD3 (8 PALET + CUSTOM SEED) ───────────────
            item(key = "accent_card") {
                val activeKey = normalizePaletteKey(uiState.selectedAccent)

                SettingsSectionCard(
                    title = "Tema Antarmuka (MD3)",
                    subtitle = "${com.noir.lynx.core.locale.localizedUiText("Aktif: ${activePalette.name}")} • ${com.noir.lynx.core.locale.localizedUiText("Menampilkan Primary, Container, Secondary & Tertiary pada mode aktif")}",
                    icon = Icons.Default.Palette,
                    accent = currentAccent
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentSwatchGrid(
                            accents = accents,
                            selectedKey = activeKey,
                            isDark = isDark,
                            onSelect = { key ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setAccentColor(key)
                            }
                        )

                        val isCustom = activeKey == "custom"
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showCustomSeedDialog = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCustom) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (isCustom) 1.5.dp else 0.8.dp,
                                if (isCustom) MaterialTheme.colorScheme.primary else BorderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 54.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val customSeedPreviewColor = parseHexColorOrNull(uiState.customSeedHex) ?: currentAccent
                                val customSeedIconTint = if (customSeedPreviewColor.luminance() > 0.45f) Color(0xFF1A1C1E) else Color.White
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(customSeedPreviewColor)
                                        .border(BorderStroke(1.dp, BorderSubtle), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Colorize,
                                        contentDescription = null,
                                        tint = customSeedIconTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "Warna Seed Kustom",
                                        color = if (isCustom) MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Racik palet Material Design 3 otomatis dari warna pilihan Anda (${uiState.customSeedHex})",
                                        color = if (isCustom) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f) else TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = if (isCustom) MaterialTheme.colorScheme.onPrimaryContainer else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── D. NOTIFIKASI & GAYA FEEDBACK PROFIL ─────────────────────────
            item(key = "feedback_card") {
                val activeFeedback = com.noir.lynx.data.ModeFeedbackCatalog.normalizeStyle(uiState.modeFeedbackStyle)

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
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (selected) 1.dp else 0.7.dp,
                                    if (selected) currentAccent.copy(alpha = 0.45f) else BorderSubtle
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
                                            text = opt.shortTitle,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = opt.description,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (activeFeedback != com.noir.lynx.data.ModeFeedbackCatalog.STYLE_DISABLED) {
                            HorizontalDivider(color = BorderGlass.copy(alpha = 0.45f))
                            LynxSwitch(
                                label = com.noir.lynx.data.ModeFeedbackCatalog.MORPH_SWITCH_TITLE,
                                subLabel = com.noir.lynx.data.ModeFeedbackCatalog.MORPH_SWITCH_SUBTITLE,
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
                                                "src_cfg=''; " +
                                                "if [ -s /data/adb/modules/Lynx/config.json ]; then src_cfg='/data/adb/modules/Lynx/config.json'; " +
                                                "elif [ -s /data/adb/lynx/config.json ]; then src_cfg='/data/adb/lynx/config.json'; fi; " +
                                                "if [ -n \"\$src_cfg\" ]; then " +
                                                "cp -f \"\$src_cfg\" /sdcard/Lynx/lynx_config_backup.json && " +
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
                                val qLynxd = ShellEscape.quote(LynxRepository.getLynxdPath())
                                val resolveBinSnippet =
                                    "lynxd_bin=$qLynxd; " +
                                        "if [ ! -x \"\$lynxd_bin\" ]; then " +
                                        "for cand in /data/adb/modules/Lynx/system/bin/lynxd /data/adb/lynx/bin/lynxd; do " +
                                        "if [ -x \"\$cand\" ]; then lynxd_bin=\"\$cand\"; break; fi; " +
                                        "done; fi; "
                                when (chosen) {
                                    SettingsConfirmAction.RESTORE_CONFIG_BACKUP -> {
                                        val res = Shell.cmd(
                                            resolveBinSnippet +
                                                "dst_cfg='/data/adb/lynx/config.json'; " +
                                                "[ -d /data/adb/modules/Lynx ] && dst_cfg='/data/adb/modules/Lynx/config.json'; " +
                                                "if [ -s /sdcard/Lynx/lynx_config_backup.json ]; then " +
                                                "mkdir -p \"\$(dirname \"\$dst_cfg\")\" 2>/dev/null; " +
                                                "cp -f /sdcard/Lynx/lynx_config_backup.json \"\$dst_cfg\" && chmod 644 \"\$dst_cfg\" && " +
                                                "([ -s /sdcard/Lynx/lynx_app_rules_backup.json ] && cp -f /sdcard/Lynx/lynx_app_rules_backup.json /data/adb/lynx/app_rules.json || true) && " +
                                                "if [ -x \"\$lynxd_bin\" ]; then \"\$lynxd_bin\" profile apply balance --silent >/dev/null 2>&1 && echo OK; else echo OK; fi; fi"
                                        ).exec()
                                        res.isSuccess && res.out.any { it.trim() == "OK" }
                                    }
                                    SettingsConfirmAction.RESET_CONFIG_DEFAULT -> {
                                        Shell.cmd("rm -f /data/adb/modules/Lynx/config.json /data/adb/lynx/config.json /dev/lynx_session_hz_override /dev/lynx_hud_override /data/adb/lynx/hud_override 2>/dev/null").exec()
                                        LynxRepository.readState()
                                        val res = Shell.cmd(
                                            resolveBinSnippet +
                                                "if [ -x \"\$lynxd_bin\" ]; then \"\$lynxd_bin\" profile apply balance --silent >/dev/null 2>&1 && echo OK; else echo OK; fi"
                                        ).exec()
                                        res.isSuccess && res.out.any { it.trim() == "OK" }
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
                    val confirmTextColor = if (action == SettingsConfirmAction.RESET_CONFIG_DEFAULT) {
                        LocalLynxSemanticColors.current.onDanger
                    } else {
                        LocalLynxSemanticColors.current.onWarn
                    }
                    Text(confirmLabel, color = confirmTextColor, fontWeight = FontWeight.Bold)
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
    accents: List<LynxMd3Palette>,
    selectedKey: String,
    isDark: Boolean,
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
                        val isSelected = selectedKey == item.id
                        val scheme = if (isDark) item.dark else item.light
                        val itemDesc = localizedUiText("Pilih tema warna ${item.name}")
                        Surface(
                            onClick = { onSelect(item.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (isSelected) 1.5.dp else 0.8.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else BorderSubtle
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 66.dp)
                                .semantics { contentDescription = itemDesc }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                // 4-Segment Material Design 3 Tonal Swatch Strip (matching reference Explorer)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f), RoundedCornerShape(6.dp)),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Box(Modifier.weight(1.8f).fillMaxHeight().background(scheme.primary))
                                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.primaryContainer))
                                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.secondary))
                                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.tertiary))
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = item.name,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.category,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f) else TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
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
