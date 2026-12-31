package com.noir.lynx.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestorePage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.BuildConfig
import com.noir.lynx.R
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.ModeFeedbackCatalog
import com.noir.lynx.data.NativeEngineStatus
import com.noir.lynx.designsystem.controls.CustomSeedColorDialog
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.theme.LocalLynxPalette
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.designsystem.theme.LynxDisplayScale
import com.noir.lynx.designsystem.theme.normalizePaletteKey
import com.noir.lynx.designsystem.theme.parseHexColorOrNull
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import com.noir.lynx.feature.settings.ui.AboutEngineSheetContent
import com.noir.lynx.feature.settings.ui.ActiveSettingsSheet
import com.noir.lynx.feature.settings.ui.BackupSheetContent
import com.noir.lynx.feature.settings.ui.DisplayScaleSheetContent
import com.noir.lynx.feature.settings.ui.DonateSheetContent
import com.noir.lynx.feature.settings.ui.ExportProgressSheetContent
import com.noir.lynx.feature.settings.ui.FeedbackSheetContent
import com.noir.lynx.feature.settings.ui.IconStyleSheetContent
import com.noir.lynx.feature.settings.ui.LanguageSheetContent
import com.noir.lynx.feature.settings.ui.ReportBugSheetContent
import com.noir.lynx.feature.settings.ui.SettingsDaemonAlertBanner
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInlineModeRow
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.SettingsNavRow
import com.noir.lynx.feature.settings.ui.SettingsPaletteDotStrip
import com.noir.lynx.feature.settings.ui.SettingsSheetScaffold
import com.noir.lynx.feature.settings.ui.ThemePaletteSheetContent
import com.noir.lynx.feature.settings.ui.openExternalUrl
import com.noir.lynx.feature.system.data.DiagnosticZipResult
import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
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
 * SettingsTabContent — Calm Material 3 Grouped Inset List (Opsi A).
 * Progressive disclosure via ModalBottomSheet; zero nested border soup.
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
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val safeColor = if (isDark) sem.safe else sem.onSafeContainer
    val activePalette = LocalLynxPalette.current

    var rootEnv by remember { mutableStateOf<RootEnvironmentInfo?>(null) }
    var chipsetLabel by remember { mutableStateOf("...") }
    var moduleVersion by remember { mutableStateOf("${BuildConfig.MODULE_VERSION_NAME} (rev ${BuildConfig.BUNDLED_LYNXD_REV})") }
    var liveDaemonStatus by remember { mutableStateOf<NativeEngineStatus?>(uiState.nativeStatus) }
    var isRestartingDaemon by remember { mutableStateOf(false) }

    var hasConfigBackup by remember { mutableStateOf(false) }
    var isConfigBusy by remember { mutableStateOf(false) }
    var feedbackBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var pendingConfirm by remember { mutableStateOf<SettingsConfirmAction?>(null) }
    var activeSheet by remember { mutableStateOf<ActiveSettingsSheet?>(null) }
    var showCustomSeedDialog by remember { mutableStateOf(false) }

    // Live interactive diagnostic export state (runs independently of sheet visibility)
    var isExportingArchive by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var exportStep by remember { mutableIntStateOf(0) }
    var exportTotalSteps by remember { mutableIntStateOf(0) }
    var exportLabel by remember { mutableStateOf("") }
    var exportResult by remember { mutableStateOf<DiagnosticZipResult?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }

    fun startDiagnosticExport() {
        activeSheet = ActiveSettingsSheet.EXPORT
        if (isExportingArchive) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        isExportingArchive = true
        exportProgress = 0.04f
        exportStep = 0
        exportTotalSteps = 15
        exportLabel = context.getString(R.string.settings_v2_row_export_busy)
        exportResult = null
        exportError = null
        coroutineScope.launch {
            val res = LogDiagnosticsRepository.buildDiagnosticZipDetailed(
                context = context,
                includeFullDevicePassport = true,
                mirrorToDownloads = true,
                onProgress = { frac, step, total, label ->
                    exportProgress = frac
                    exportStep = step
                    exportTotalSteps = total
                    exportLabel = label
                }
            )
            isExportingArchive = false
            if (res != null) {
                exportProgress = 1f
                exportResult = res
            } else {
                exportError = context.getString(R.string.settings_v2_report_zip_failed)
            }
        }
    }

    suspend fun refreshSettingsTelemetry() {
        val checkedRoot = RootCapabilityChecker.check()
        val nativeStat = runCatching { LynxRepository.readNativeStatus() }.getOrNull()
        val probe = withContext(Dispatchers.IO) {
            val out = Shell.cmd(
                "echo \"MOD:$(grep '^version=' /data/adb/modules/Lynx/module.prop 2>/dev/null | head -n 1 | cut -d= -f2-)\"; " +
                    "echo \"DT:$(tr -d '\\0' < /proc/device-tree/compatible 2>/dev/null | tr '[:upper:]' '[:lower:]')\"; " +
                    "echo \"BK:$([ -s /sdcard/Lynx/backups/lynx_config_backup.json ] || [ -s /sdcard/Lynx/lynx_config_backup.json ] && echo 1 || echo 0)\""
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
            probe.second.contains("mediatek") || probe.second.contains("mt6") || probe.second.contains("mt8") -> "MediaTek"
            probe.second.contains("qcom") || probe.second.contains("qualcomm") -> "Snapdragon"
            probe.second.contains("exynos") || probe.second.contains("samsung") -> "Exynos"
            probe.second.contains("tensor") || probe.second.contains("google,gs") -> "Tensor"
            probe.second.contains("sprd") || probe.second.contains("unisoc") -> "Unisoc"
            else -> "Generic Linux"
        }

        rootEnv = checkedRoot
        if (nativeStat != null) liveDaemonStatus = nativeStat
        chipsetLabel = resolvedSoc
        hasConfigBackup = probe.third
        if (probe.first.isNotBlank()) {
            moduleVersion = "${probe.first} (rev ${BuildConfig.BUNDLED_LYNXD_REV})"
        }
    }

    fun restartDaemon() {
        if (isRestartingDaemon) return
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
                false to context.getString(R.string.settings_v2_engine_restarted_ok)
            } else {
                true to context.getString(R.string.settings_v2_engine_restarted_fail)
            }
            isRestartingDaemon = false
        }
    }

    LaunchedEffect(Unit) {
        viewModel.syncHudPrefs(context)
        LynxDisplayScale.ensureLoaded(context)
        refreshSettingsTelemetry()
    }

    LaunchedEffect(uiState.nativeStatus, uiState.socPlatformName) {
        if (uiState.nativeStatus != null) liveDaemonStatus = uiState.nativeStatus
        if (uiState.socPlatformName.isNotBlank() && !uiState.socPlatformName.equals("Unknown", ignoreCase = true)) {
            chipsetLabel = uiState.socPlatformName
        }
    }

    val activeScaleMode by LynxDisplayScale.modeFlow.collectAsState()
    val scaleShort = when (activeScaleMode) {
        LynxDisplayScale.MODE_COMPACT -> stringResource(R.string.settings_v2_scale_short_compact)
        LynxDisplayScale.MODE_LARGE -> stringResource(R.string.settings_v2_scale_short_large)
        LynxDisplayScale.MODE_SYSTEM -> stringResource(R.string.settings_v2_scale_short_system)
        else -> stringResource(R.string.settings_v2_scale_short_stabilized)
    }

    val currentLanguage = AppLocale.selected(context)
    val langShort = when (currentLanguage) {
        AppLocale.INDONESIAN -> stringResource(R.string.settings_v2_lang_short_id)
        AppLocale.ENGLISH -> stringResource(R.string.settings_v2_lang_short_en)
        else -> stringResource(R.string.settings_v2_lang_short_system)
    }

    val activeFeedback = ModeFeedbackCatalog.normalizeStyle(uiState.modeFeedbackStyle)
    val feedbackShort = when (activeFeedback) {
        ModeFeedbackCatalog.STYLE_JEWEL_TOP -> stringResource(R.string.settings_v2_fb_short_top)
        ModeFeedbackCatalog.STYLE_JEWEL_BOTTOM -> stringResource(R.string.settings_v2_fb_short_bottom)
        ModeFeedbackCatalog.STYLE_SYSTEM_TOAST -> stringResource(R.string.settings_v2_fb_short_toast)
        ModeFeedbackCatalog.STYLE_STATUS_BAR -> stringResource(R.string.settings_v2_fb_short_notif)
        else -> stringResource(R.string.settings_v2_fb_short_off)
    }

    val activePaletteKey = normalizePaletteKey(uiState.selectedAccent)
    val paletteShort = if (activePaletteKey == "custom") {
        stringResource(R.string.settings_v2_custom_short)
    } else {
        activePalette.name.substringBefore(" ")
    }
    val paletteDotColors = remember(activePaletteKey, activePalette, uiState.customSeedHex, isDark) {
        if (activePaletteKey == "custom") {
            val seed = parseHexColorOrNull(uiState.customSeedHex) ?: currentAccent
            listOf(seed, seed.copy(alpha = 0.7f), seed.copy(alpha = 0.45f), seed.copy(alpha = 0.28f))
        } else {
            val scheme = if (isDark) activePalette.dark else activePalette.light
            listOf(scheme.primary, scheme.primaryContainer, scheme.secondary, scheme.tertiary)
        }
    }

    val daemonRunning = liveDaemonStatus?.daemonRunning == true
    val daemonPid = liveDaemonStatus?.daemonPid ?: 0
    val isSpoofed = uiState.state.isSpoofed
    val rootGranted = rootEnv?.isRootGranted == true
    val rootLabel = when {
        rootEnv == null -> "..."
        !rootGranted -> stringResource(R.string.settings_v2_root_unavailable)
        else -> rootEnv?.rootManager ?: "Root"
    }
    val selinuxVal = rootEnv?.selinuxMode ?: uiState.selinuxMode
    val activeProfileLabel = AppLocale.profileBadgeLabel(
        context,
        liveDaemonStatus?.activeProfile ?: uiState.state.activeProfile
    )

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

    val activeIconStyle = if (uiState.iconStyle == "tonal") "tonal" else "neutral"
    val iconStyleShort = stringResource(
        if (activeIconStyle == "tonal") R.string.settings_v2_icon_style_tonal
        else R.string.settings_v2_icon_style_neutral
    )

    val listState = rememberLazyListState()
    var isPullRefreshingSettings by remember { mutableStateOf(false) }
    val isHeaderScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    // Light Mode uses a soft tonal canvas (`surfaceContainerHigh`) so crisp white inset cards pop clearly.
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        // Pinned typographic header (stays fixed at top; subtle hairline when scrolled)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.settings_v2_title),
                color = cs.onBackground,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            )
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
        HorizontalDivider(
            color = if (isHeaderScrolled) cs.outlineVariant.copy(alpha = 0.42f) else Color.Transparent,
            thickness = 0.6.dp
        )

        LynxPullToRefreshBox(
            isRefreshing = isPullRefreshingSettings,
            onRefresh = {
                if (isPullRefreshingSettings) return@LynxPullToRefreshBox
                isPullRefreshingSettings = true
                coroutineScope.launch {
                    try {
                        refreshSettingsTelemetry()
                    } finally {
                        isPullRefreshingSettings = false
                    }
                }
            },
            enabled = activeSheet == null &&
                pendingConfirm == null &&
                !showCustomSeedDialog &&
                !isRestartingDaemon &&
                !isConfigBusy &&
                !isExportingArchive,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Optional feedback banner after actions
            if (feedbackBanner != null) {
                item(key = "feedback_banner") {
                    val (isErr, msg) = feedbackBanner!!
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isErr) cs.errorContainer else cs.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isErr) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (isErr) cs.onErrorContainer else cs.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = msg,
                                color = if (isErr) cs.onErrorContainer else cs.onPrimaryContainer,
                                fontSize = 12.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { feedbackBanner = null },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.settings_v2_close),
                                    tint = if (isErr) cs.onErrorContainer else cs.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Opsi A: Quiet alert banner ONLY when lynxd has stopped
            if (liveDaemonStatus != null && !daemonRunning) {
                item(key = "daemon_alert") {
                    SettingsDaemonAlertBanner(
                        isRestarting = isRestartingDaemon,
                        onStartDaemon = { restartDaemon() }
                    )
                }
            }

            // ── TAMPILAN ─────────────────────────────────────────────────────
            item(key = "grp_display") {
                SettingsGroupLabel(stringResource(R.string.settings_v2_group_display))
                SettingsGroupCard {
                    SettingsInlineModeRow(
                        activeMode = uiState.themeMode.ifBlank { "system" },
                        isDark = isDark,
                        onSelectMode = { key ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.setThemeMode(key)
                        }
                    )
                    SettingsInsetDivider(fullWidth = true)
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_palette),
                        icon = Icons.Rounded.Palette,
                        onClick = { activeSheet = ActiveSettingsSheet.THEME },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SettingsPaletteDotStrip(paletteDotColors)
                                Text(
                                    text = paletteShort,
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    )
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_icon_style),
                        icon = Icons.Rounded.GridView,
                        trailingText = iconStyleShort,
                        onClick = { activeSheet = ActiveSettingsSheet.ICON_STYLE }
                    )
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_scale),
                        icon = Icons.Rounded.AspectRatio,
                        trailingText = scaleShort,
                        onClick = { activeSheet = ActiveSettingsSheet.SCALE }
                    )
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_language),
                        icon = Icons.Rounded.Language,
                        trailingText = langShort,
                        onClick = { activeSheet = ActiveSettingsSheet.LANGUAGE }
                    )
                }
            }

            // ── PERILAKU ─────────────────────────────────────────────────────
            item(key = "grp_behavior") {
                SettingsGroupLabel(stringResource(R.string.settings_v2_group_behavior))
                SettingsGroupCard {
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_feedback),
                        icon = Icons.Rounded.NotificationsActive,
                        trailingText = feedbackShort,
                        onClick = { activeSheet = ActiveSettingsSheet.FEEDBACK }
                    )
                }
            }

            // ── DATA & DIAGNOSTIK ────────────────────────────────────────────
            item(key = "grp_data") {
                SettingsGroupLabel(stringResource(R.string.settings_v2_group_data))
                SettingsGroupCard {
                    SettingsNavRow(
                        title = stringResource(
                            if (isExportingArchive) R.string.settings_v2_row_export_busy
                            else R.string.settings_v2_row_export
                        ),
                        subtitle = if (isExportingArchive) {
                            "${(exportProgress * 100f).toInt()}% · $exportLabel"
                        } else {
                            stringResource(R.string.settings_v2_row_export_sub)
                        },
                        icon = Icons.Rounded.Archive,
                        isLoading = isExportingArchive,
                        enabled = !isConfigBusy,
                        onClick = { startDiagnosticExport() }
                    )
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_backup),
                        icon = Icons.Rounded.Backup,
                        trailingText = stringResource(
                            if (hasConfigBackup) R.string.settings_v2_backup_available
                            else R.string.settings_v2_backup_empty
                        ),
                        trailingColor = if (hasConfigBackup) safeColor else cs.onSurfaceVariant,
                        onClick = { activeSheet = ActiveSettingsSheet.BACKUP }
                    )
                }
            }

            // ── TENTANG ──────────────────────────────────────────────────────
            item(key = "grp_about") {
                SettingsGroupLabel(stringResource(R.string.settings_v2_group_about))
                SettingsGroupCard {
                    val aboutSub = when {
                        isSpoofed -> stringResource(R.string.settings_v2_about_spoofed)
                        rootEnv == null -> stringResource(
                            if (daemonRunning) R.string.settings_v2_engine_running
                            else R.string.settings_v2_engine_stopped_title
                        )
                        daemonRunning && daemonPid > 0 -> stringResource(R.string.settings_v2_about_engine_pid, daemonPid, rootLabel)
                        daemonRunning -> stringResource(R.string.settings_v2_about_engine_on, rootLabel)
                        else -> stringResource(R.string.settings_v2_about_engine_off, rootLabel)
                    }
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_engine_device),
                        subtitle = aboutSub,
                        subtitleColor = if (isSpoofed) cs.tertiary else cs.onSurfaceVariant,
                        icon = Icons.Rounded.Memory,
                        iconTint = if (isSpoofed) cs.tertiary else null,
                        trailingText = stringResource(
                            if (daemonRunning) R.string.settings_v2_state_on else R.string.settings_v2_state_off
                        ),
                        trailingColor = if (daemonRunning) safeColor else cs.error,
                        trailingMono = true,
                        onClick = { activeSheet = ActiveSettingsSheet.ABOUT }
                    )
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_report),
                        icon = Icons.Rounded.BugReport,
                        onClick = { activeSheet = ActiveSettingsSheet.REPORT }
                    )
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_developer),
                        subtitle = "github.com/Zy0x",
                        icon = Icons.Rounded.Person,
                        trailingText = "Noir",
                        trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = { openExternalUrl(context, LynxFeedbackClient.GITHUB_PROFILE_URL) }
                    )
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_row_donate),
                        icon = Icons.Rounded.Favorite,
                        trailingText = stringResource(R.string.settings_v2_donate_short),
                        onClick = { activeSheet = ActiveSettingsSheet.DONATE }
                    )
                }
            }

            // Quiet branding footer — strictly "Lynx" (never "Lynx Companion")
            item(key = "footer") {
                Text(
                    text = "Lynx v${BuildConfig.VERSION_NAME} · Modul ${BuildConfig.MODULE_VERSION_NAME}",
                    color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp, bottom = 6.dp)
                )
                Spacer(modifier = Modifier.height(126.dp).navigationBarsPadding())
            }
        }
        }
    }

    // ── PROGRESSIVE DISCLOSURE SHEETS ────────────────────────────────────────
    when (activeSheet) {
        ActiveSettingsSheet.THEME -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_palette),
            onDismiss = { activeSheet = null }
        ) {
            ThemePaletteSheetContent(
                activePaletteKey = activePaletteKey,
                customSeedHex = uiState.customSeedHex,
                isDark = isDark,
                onSelectPalette = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.setAccentColor(key)
                    activeSheet = null
                },
                onOpenCustomSeed = {
                    activeSheet = null
                    showCustomSeedDialog = true
                }
            )
        }

        ActiveSettingsSheet.ICON_STYLE -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_icon_style),
            onDismiss = { activeSheet = null }
        ) {
            IconStyleSheetContent(
                activeStyle = activeIconStyle,
                onSelect = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.setIconStyle(key)
                    activeSheet = null
                }
            )
        }

        ActiveSettingsSheet.SCALE -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_scale),
            onDismiss = { activeSheet = null }
        ) {
            DisplayScaleSheetContent(
                activeMode = activeScaleMode,
                onSelect = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    LynxDisplayScale.setMode(context, key)
                    activeSheet = null
                }
            )
        }

        ActiveSettingsSheet.LANGUAGE -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_language),
            onDismiss = { activeSheet = null }
        ) {
            LanguageSheetContent(
                activeTag = currentLanguage,
                onSelect = { tag ->
                    if (currentLanguage != tag) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeSheet = null
                        AppLocale.notifyLocaleChanged(context, tag)
                        (context as? ComponentActivity)?.recreate()
                    } else {
                        activeSheet = null
                    }
                }
            )
        }

        ActiveSettingsSheet.FEEDBACK -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_feedback),
            onDismiss = { activeSheet = null }
        ) {
            FeedbackSheetContent(
                activeStyle = activeFeedback,
                dualMorph = uiState.modeFeedbackDualMorph,
                onSelectStyle = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.setModeFeedbackStyle(context, key)
                },
                onToggleDualMorph = { enabled ->
                    viewModel.setModeFeedbackDualMorph(context, enabled)
                }
            )
        }

        ActiveSettingsSheet.EXPORT -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_export),
            onDismiss = { activeSheet = null }
        ) {
            ExportProgressSheetContent(
                isRunning = isExportingArchive,
                progressFraction = exportProgress,
                currentStep = exportStep,
                totalSteps = exportTotalSteps,
                statusLabel = exportLabel,
                result = exportResult,
                errorMessage = exportError,
                onRetry = { startDiagnosticExport() },
                onDone = { activeSheet = null },
                onPathCopied = { path ->
                    feedbackBanner = false to context.getString(R.string.settings_v2_export_path_copied, path)
                }
            )
        }

        ActiveSettingsSheet.BACKUP -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_backup),
            onDismiss = { activeSheet = null }
        ) {
            BackupSheetContent(
                hasBackup = hasConfigBackup,
                isBusy = isConfigBusy,
                onBackup = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isConfigBusy = true
                    coroutineScope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val res = Shell.cmd(
                                "mkdir -p /sdcard/Lynx/backups 2>/dev/null; " +
                                    "src_cfg=''; " +
                                    "if [ -s /data/adb/modules/Lynx/config.json ]; then src_cfg='/data/adb/modules/Lynx/config.json'; " +
                                    "elif [ -s /data/adb/lynx/config.json ]; then src_cfg='/data/adb/lynx/config.json'; fi; " +
                                    "if [ -n \"\$src_cfg\" ]; then " +
                                    "cp -f \"\$src_cfg\" /sdcard/Lynx/backups/lynx_config_backup.json && " +
                                    "([ -s /data/adb/lynx/app_rules.json ] && cp -f /data/adb/lynx/app_rules.json /sdcard/Lynx/backups/lynx_app_rules_backup.json || true) && " +
                                    "echo OK; fi"
                            ).exec().out
                            res.any { it.trim() == "OK" }
                        }
                        refreshSettingsTelemetry()
                        activeSheet = null
                        feedbackBanner = if (ok) {
                            false to context.getString(R.string.settings_v2_backup_saved)
                        } else {
                            true to context.getString(R.string.settings_v2_backup_failed)
                        }
                        isConfigBusy = false
                    }
                },
                onRequestRestore = {
                    activeSheet = null
                    pendingConfirm = SettingsConfirmAction.RESTORE_CONFIG_BACKUP
                },
                onRequestReset = {
                    activeSheet = null
                    pendingConfirm = SettingsConfirmAction.RESET_CONFIG_DEFAULT
                }
            )
        }

        ActiveSettingsSheet.ABOUT -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_engine_device),
            onDismiss = { activeSheet = null }
        ) {
            AboutEngineSheetContent(
                daemonRunning = daemonRunning,
                daemonPid = daemonPid,
                activeProfileLabel = activeProfileLabel,
                moduleVersion = moduleVersion,
                rootManagerLabel = rootLabel,
                isRootGranted = rootGranted,
                chipsetLabel = chipsetLabel,
                isSpoofed = isSpoofed,
                selinuxMode = selinuxVal,
                isRestarting = isRestartingDaemon,
                onRestartDaemon = { restartDaemon() }
            )
        }

        ActiveSettingsSheet.DONATE -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_donate),
            onDismiss = { activeSheet = null }
        ) {
            DonateSheetContent()
        }

        ActiveSettingsSheet.REPORT -> SettingsSheetScaffold(
            title = stringResource(R.string.settings_v2_row_report),
            onDismiss = { activeSheet = null }
        ) {
            ReportBugSheetContent(
                moduleVersion = moduleVersion,
                chipsetLabel = chipsetLabel,
                selinuxMode = selinuxVal,
                rootManagerLabel = rootLabel,
                daemonRunning = daemonRunning,
                isSpoofed = isSpoofed,
                activeProfileLabel = activeProfileLabel,
                onToastMessage = { isErr, msg ->
                    feedbackBanner = isErr to msg
                }
            )
        }

        null -> Unit
    }

    // ── CONFIRMATION DIALOG FOR SENSITIVE ACTIONS ────────────────────────────
    pendingConfirm?.let { action ->
        val isReset = action == SettingsConfirmAction.RESET_CONFIG_DEFAULT
        AlertDialog(
            onDismissRequest = { if (!isConfigBusy) pendingConfirm = null },
            icon = {
                Icon(
                    imageVector = if (isReset) Icons.Rounded.Warning else Icons.Rounded.RestorePage,
                    contentDescription = null,
                    tint = if (isReset) cs.error else cs.tertiary
                )
            },
            title = {
                Text(
                    text = stringResource(
                        if (isReset) R.string.settings_v2_confirm_reset_title
                        else R.string.settings_v2_confirm_restore_title
                    ),
                    color = cs.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            },
            text = {
                Text(
                    text = stringResource(
                        if (isReset) R.string.settings_v2_confirm_reset_body
                        else R.string.settings_v2_confirm_restore_body
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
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
                                                "bk_cfg=''; " +
                                                "if [ -s /sdcard/Lynx/backups/lynx_config_backup.json ]; then bk_cfg='/sdcard/Lynx/backups/lynx_config_backup.json'; " +
                                                "elif [ -s /sdcard/Lynx/lynx_config_backup.json ]; then bk_cfg='/sdcard/Lynx/lynx_config_backup.json'; fi; " +
                                                "bk_rules=''; " +
                                                "if [ -s /sdcard/Lynx/backups/lynx_app_rules_backup.json ]; then bk_rules='/sdcard/Lynx/backups/lynx_app_rules_backup.json'; " +
                                                "elif [ -s /sdcard/Lynx/lynx_app_rules_backup.json ]; then bk_rules='/sdcard/Lynx/lynx_app_rules_backup.json'; fi; " +
                                                "if [ -n \"\$bk_cfg\" ]; then " +
                                                "mkdir -p \"\$(dirname \"\$dst_cfg\")\" 2>/dev/null; " +
                                                "cp -f \"\$bk_cfg\" \"\$dst_cfg\" && chmod 644 \"\$dst_cfg\" && " +
                                                "([ -n \"\$bk_rules\" ] && cp -f \"\$bk_rules\" /data/adb/lynx/app_rules.json || true) && " +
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
                                !ok -> true to context.getString(R.string.settings_v2_op_failed)
                                chosen == SettingsConfirmAction.RESTORE_CONFIG_BACKUP -> false to context.getString(R.string.settings_v2_restore_ok)
                                else -> false to context.getString(R.string.settings_v2_reset_ok)
                            }
                            isConfigBusy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isReset) cs.error else cs.primary,
                        contentColor = if (isReset) cs.onError else cs.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isReset) R.string.settings_v2_confirm_reset_btn
                            else R.string.settings_v2_confirm_restore_btn
                        ),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingConfirm = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.settings_v2_cancel), color = cs.onSurfaceVariant)
                }
            },
            containerColor = cs.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 0.dp
        )
    }
}
