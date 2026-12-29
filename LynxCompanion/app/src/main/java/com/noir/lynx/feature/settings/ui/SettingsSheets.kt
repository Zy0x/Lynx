package com.noir.lynx.feature.settings.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RestorePage
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.noir.lynx.BuildConfig
import com.noir.lynx.R
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.ModeFeedbackCatalog
import com.noir.lynx.designsystem.theme.LynxDisplayScale
import com.noir.lynx.designsystem.theme.LynxMd3Palettes
import com.noir.lynx.designsystem.theme.parseHexColorOrNull
import com.noir.lynx.feature.settings.data.FeedbackKind
import com.noir.lynx.feature.settings.data.FeedbackSubmissionPayload
import com.noir.lynx.feature.settings.data.FeedbackSubmitResult
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
import kotlinx.coroutines.launch
import java.io.File

internal enum class ActiveSettingsSheet {
    THEME,
    SCALE,
    LANGUAGE,
    FEEDBACK,
    BACKUP,
    ABOUT,
    DONATE,
    REPORT
}

internal fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

internal fun shareDiagnosticZip(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Lynx Diagnostic Package")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.settings_v2_export_share_chooser)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheetScaffold(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cs = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    color = cs.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.settings_v2_close),
                        tint = cs.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

@Composable
internal fun ThemePaletteSheetContent(
    activePaletteKey: String,
    customSeedHex: String,
    isDark: Boolean,
    onSelectPalette: (String) -> Unit,
    onOpenCustomSeed: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cols = if (maxWidth < 280.dp) 1 else 2
        val rows = remember(cols) { LynxMd3Palettes.chunked(cols) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { pal ->
                        val selected = activePaletteKey == pal.id
                        val scheme = if (isDark) pal.dark else pal.light
                        Surface(
                            onClick = { onSelectPalette(pal.id) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 0.7.dp,
                                if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 70.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(
                                            0.7.dp,
                                            cs.outline.copy(alpha = 0.30f),
                                            RoundedCornerShape(6.dp)
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Box(Modifier.weight(1.7f).fillMaxHeight().background(scheme.primary))
                                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.primaryContainer))
                                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.secondary))
                                    Box(Modifier.weight(1f).fillMaxHeight().background(scheme.tertiary))
                                }
                                Column {
                                    Text(
                                        text = pal.name,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pal.category,
                                        color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    val isCustom = activePaletteKey == "custom"
    val seedColor = parseHexColorOrNull(customSeedHex) ?: cs.primary
    val seedIconTint = if (seedColor.luminance() > 0.45f) Color(0xFF1A1C1E) else Color.White

    Surface(
        onClick = onOpenCustomSeed,
        shape = RoundedCornerShape(16.dp),
        color = if (isCustom) cs.primaryContainer else cs.surfaceContainerHigh,
        border = BorderStroke(
            if (isCustom) 1.5.dp else 0.7.dp,
            if (isCustom) cs.primary else cs.outlineVariant.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(seedColor)
                    .border(0.8.dp, cs.outline.copy(alpha = 0.3f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Colorize, contentDescription = null, tint = seedIconTint, modifier = Modifier.size(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_v2_custom_seed_title),
                    color = if (isCustom) cs.onPrimaryContainer else cs.onSurface,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.settings_v2_custom_seed_sub, customSeedHex.uppercase()),
                    color = if (isCustom) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
internal fun DisplayScaleSheetContent(
    activeMode: String,
    onSelect: (String) -> Unit
) {
    val options = listOf(
        Triple(
            LynxDisplayScale.MODE_STABILIZED,
            stringResource(R.string.display_scale_stabilized),
            stringResource(R.string.display_scale_stabilized_desc)
        ),
        Triple(
            LynxDisplayScale.MODE_COMPACT,
            stringResource(R.string.display_scale_compact),
            stringResource(R.string.display_scale_compact_desc)
        ),
        Triple(
            LynxDisplayScale.MODE_LARGE,
            stringResource(R.string.display_scale_large),
            stringResource(R.string.display_scale_large_desc)
        ),
        Triple(
            LynxDisplayScale.MODE_SYSTEM,
            stringResource(R.string.display_scale_system),
            stringResource(R.string.display_scale_system_desc)
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (key, title, desc) ->
            SettingsRadioRow(
                title = title,
                subtitle = desc,
                selected = activeMode == key,
                onClick = { onSelect(key) }
            )
        }
    }
}

@Composable
internal fun LanguageSheetContent(
    activeTag: String,
    onSelect: (String) -> Unit
) {
    val options = listOf(
        Triple("system", stringResource(R.string.settings_v2_lang_system), stringResource(R.string.settings_v2_lang_system_desc)),
        Triple("id", stringResource(R.string.language_indonesian), stringResource(R.string.settings_v2_lang_id_desc)),
        Triple("en", stringResource(R.string.settings_v2_lang_en), stringResource(R.string.settings_v2_lang_en_desc))
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (tag, title, desc) ->
            SettingsRadioRow(
                title = title,
                subtitle = desc,
                selected = activeTag == tag,
                onClick = { onSelect(tag) }
            )
        }
    }
}

@Composable
internal fun FeedbackSheetContent(
    activeStyle: String,
    dualMorph: Boolean,
    onSelectStyle: (String) -> Unit,
    onToggleDualMorph: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ModeFeedbackCatalog.options.forEach { opt ->
            val (titleRes, descRes) = when (opt.key) {
                ModeFeedbackCatalog.STYLE_JEWEL_TOP -> R.string.settings_v2_fb_jewel_top to R.string.settings_v2_fb_jewel_top_desc
                ModeFeedbackCatalog.STYLE_JEWEL_BOTTOM -> R.string.settings_v2_fb_jewel_bottom to R.string.settings_v2_fb_jewel_bottom_desc
                ModeFeedbackCatalog.STYLE_SYSTEM_TOAST -> R.string.settings_v2_fb_toast to R.string.settings_v2_fb_toast_desc
                ModeFeedbackCatalog.STYLE_STATUS_BAR -> R.string.settings_v2_fb_notif to R.string.settings_v2_fb_notif_desc
                else -> R.string.settings_v2_fb_off to R.string.settings_v2_fb_off_desc
            }
            SettingsRadioRow(
                title = stringResource(titleRes),
                subtitle = stringResource(descRes),
                selected = activeStyle == opt.key,
                onClick = { onSelectStyle(opt.key) }
            )
        }

        if (activeStyle != ModeFeedbackCatalog.STYLE_DISABLED) {
            HorizontalDivider(
                color = cs.outlineVariant.copy(alpha = 0.45f),
                modifier = Modifier.padding(vertical = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable { onToggleDualMorph(!dualMorph) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_v2_fb_morph_title),
                        color = cs.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.settings_v2_fb_morph_desc),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                Switch(
                    checked = dualMorph,
                    onCheckedChange = onToggleDualMorph
                )
            }
        }
    }
}

@Composable
internal fun BackupSheetContent(
    hasBackup: Boolean,
    isBusy: Boolean,
    onBackup: () -> Unit,
    onRequestRestore: () -> Unit,
    onRequestReset: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.settings_v2_backup_hint),
            color = cs.onSurfaceVariant,
            fontSize = 12.5.sp,
            lineHeight = 18.sp
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                SettingsNavRow(
                    title = stringResource(R.string.settings_v2_backup_now),
                    subtitle = stringResource(R.string.settings_v2_backup_now_sub),
                    icon = Icons.Rounded.Backup,
                    enabled = !isBusy,
                    isLoading = isBusy,
                    onClick = onBackup
                )
                if (hasBackup) {
                    SettingsInsetDivider()
                    SettingsNavRow(
                        title = stringResource(R.string.settings_v2_restore_now),
                        subtitle = stringResource(R.string.settings_v2_restore_now_sub),
                        icon = Icons.Rounded.RestorePage,
                        iconTint = cs.tertiary,
                        enabled = !isBusy,
                        onClick = onRequestRestore
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_v2_danger_zone),
            color = cs.error,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.errorContainer.copy(alpha = 0.42f),
            border = BorderStroke(0.7.dp, cs.error.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            SettingsNavRow(
                title = stringResource(R.string.settings_v2_reset_default),
                subtitle = stringResource(R.string.settings_v2_reset_default_sub),
                icon = Icons.Rounded.RestartAlt,
                iconTint = cs.error,
                enabled = !isBusy,
                onClick = onRequestReset
            )
        }
    }
}

@Composable
internal fun AboutEngineSheetContent(
    daemonRunning: Boolean,
    daemonPid: Int,
    activeProfileLabel: String,
    moduleVersion: String,
    rootManagerLabel: String,
    isRootGranted: Boolean,
    chipsetLabel: String,
    isSpoofed: Boolean,
    selinuxMode: String,
    isRestarting: Boolean,
    onRestartDaemon: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val statusColor = if (daemonRunning) Color(0xFF39C68D) else cs.error

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (daemonRunning) R.string.settings_v2_engine_running
                        else R.string.settings_v2_engine_stopped_title
                    ),
                    color = cs.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (daemonRunning && daemonPid > 0) {
                        stringResource(R.string.settings_v2_engine_pid_profile, daemonPid, activeProfileLabel)
                    } else {
                        stringResource(R.string.settings_v2_engine_stopped_sub)
                    },
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        }
    }

    FilledTonalButton(
        onClick = onRestartDaemon,
        enabled = !isRestarting,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        if (isRestarting) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        } else {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = stringResource(
                if (daemonRunning) R.string.settings_v2_engine_reload
                else R.string.settings_v2_engine_start_full
            ),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            SheetKvRow(
                label = stringResource(R.string.settings_v2_kv_app_version),
                value = "Lynx v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f), thickness = 0.6.dp)
            SheetKvRow(
                label = stringResource(R.string.settings_v2_kv_module_version),
                value = moduleVersion
            )
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f), thickness = 0.6.dp)
            SheetKvRow(
                label = stringResource(R.string.settings_v2_kv_root),
                value = rootManagerLabel,
                valueColor = if (isRootGranted) Color(0xFF39C68D) else cs.error
            )
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f), thickness = 0.6.dp)
            SheetKvRow(
                label = stringResource(R.string.settings_v2_kv_chipset),
                value = if (isSpoofed) "$chipsetLabel · Spoof" else chipsetLabel,
                valueColor = if (isSpoofed) cs.tertiary else cs.onSurface
            )
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f), thickness = 0.6.dp)
            SheetKvRow(
                label = stringResource(R.string.settings_v2_kv_selinux),
                value = selinuxMode,
                valueColor = if (selinuxMode.equals("Enforcing", true)) Color(0xFF39C68D) else cs.tertiary
            )
        }
    }
}

@Composable
private fun SheetKvRow(
    label: String,
    value: String,
    valueColor: Color? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = cs.onSurfaceVariant,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            color = valueColor ?: cs.onSurface,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun DonateSheetContent() {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    Text(
        text = stringResource(R.string.settings_v2_donate_intro),
        color = cs.onSurfaceVariant,
        fontSize = 12.5.sp,
        lineHeight = 18.sp
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            // Ko-fi — dark slate backing preserves white cup + coral heart in both Dark & Light mode
            DonateProviderRow(
                iconRes = R.drawable.ic_kofi,
                badgeBg = Color(0xFF23272F),
                title = "Ko-fi",
                subtitle = "ko-fi.com/zy0x_noir",
                onClick = { openExternalUrl(context, LynxFeedbackClient.DONATE_KOFI_URL) }
            )
            SettingsInsetDivider(fullWidth = false)
            // Saweria — deep amber-charcoal backing keeps white kettle + golden coin crisp in both modes
            DonateProviderRow(
                iconRes = R.drawable.ic_saweria,
                badgeBg = Color(0xFF2E2314),
                title = "Saweria",
                subtitle = "saweria.co/zy0x",
                onClick = { openExternalUrl(context, LynxFeedbackClient.DONATE_SAWERIA_URL) }
            )
            SettingsInsetDivider(fullWidth = false)
            // PayPal — soft sky backing matches official two-tone blue PP mark
            DonateProviderRow(
                iconRes = R.drawable.ic_paypal,
                badgeBg = Color(0xFFEAF4FF),
                title = "PayPal",
                subtitle = "paypal.me/theamagenta",
                onClick = { openExternalUrl(context, LynxFeedbackClient.DONATE_PAYPAL_URL) }
            )
        }
    }
}

@Composable
private fun DonateProviderRow(
    iconRes: Int,
    badgeBg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 62.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(badgeBg)
                .border(0.7.dp, Color.Black.copy(alpha = 0.08f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = title,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = cs.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = cs.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun ReportBugSheetContent(
    moduleVersion: String,
    chipsetLabel: String,
    selinuxMode: String,
    rootManagerLabel: String,
    daemonRunning: Boolean,
    isSpoofed: Boolean,
    activeProfileLabel: String,
    onToastMessage: (Boolean, String) -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var kind by rememberSaveable { mutableStateOf(FeedbackKind.BUG) }
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var includeSysInfo by rememberSaveable { mutableStateOf(true) }
    var attachFullZip by rememberSaveable { mutableStateOf(true) }

    var isWorking by remember { mutableStateOf(false) }
    var progressLabel by remember { mutableStateOf("") }
    var statusState by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // isError to msg
    var lastZipFile by remember { mutableStateOf<File?>(null) }

    val androidRelease = remember { android.os.Build.VERSION.RELEASE.orEmpty() }
    val isEn = AppLocale.isEnglish(context)
    val systemSummary = remember(isEn, moduleVersion, chipsetLabel, selinuxMode, rootManagerLabel, daemonRunning, isSpoofed, activeProfileLabel) {
        if (isEn) {
            buildString {
                appendLine("App: Lynx v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Module: $moduleVersion")
                appendLine("Chipset: $chipsetLabel${if (isSpoofed) " (spoof detected)" else ""}")
                appendLine("Android: $androidRelease · SELinux: $selinuxMode · Root: $rootManagerLabel")
                appendLine("Engine: ${if (daemonRunning) "Active" else "Stopped"} · Profile: $activeProfileLabel")
            }.trim()
        } else {
            buildString {
                appendLine("App: Lynx v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Modul: $moduleVersion")
                appendLine("Chipset: $chipsetLabel${if (isSpoofed) " (spoof terdeteksi)" else ""}")
                appendLine("Android: $androidRelease · SELinux: $selinuxMode · Root: $rootManagerLabel")
                appendLine("Mesin: ${if (daemonRunning) "Aktif" else "Berhenti"} · Profil: $activeProfileLabel")
            }.trim()
        }
    }
    val edgeConfigured = LynxFeedbackClient.isEdgeConfigured

    val errTitleShort = stringResource(R.string.settings_v2_report_err_title)
    val errDescEmpty = stringResource(R.string.settings_v2_report_err_desc)
    val errZipLarge = stringResource(R.string.settings_v2_report_err_zip_large)
    val msgCopied = stringResource(R.string.settings_v2_report_copied)
    val msgNotCfg = stringResource(R.string.settings_v2_report_edge_unconfigured)
    val msgZipFailed = stringResource(R.string.settings_v2_report_zip_failed)

    // Segmented Bug / Suggestion selector
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                FeedbackKind.BUG to (Icons.Rounded.BugReport to stringResource(R.string.settings_v2_report_kind_bug)),
                FeedbackKind.SUGGESTION to (Icons.Rounded.Lightbulb to stringResource(R.string.settings_v2_report_kind_suggestion))
            ).forEach { (k, pair) ->
                val sel = kind == k
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (sel) cs.primaryContainer else Color.Transparent)
                        .clickable {
                            kind = k
                            if (k == FeedbackKind.BUG) attachFullZip = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            pair.first,
                            contentDescription = null,
                            tint = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = pair.second,
                            color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            fontSize = 12.5.sp,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    // Honest status banner when Supabase Edge URL isn't configured in build
    if (!edgeConfigured) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cs.tertiaryContainer.copy(alpha = 0.52f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    tint = cs.onTertiaryContainer,
                    modifier = Modifier.size(18.dp).padding(top = 1.dp)
                )
                Text(
                    text = msgNotCfg,
                    color = cs.onTertiaryContainer,
                    fontSize = 11.8.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }

    OutlinedTextField(
        value = title,
        onValueChange = { if (it.length <= LynxFeedbackClient.MAX_TITLE_LEN) title = it },
        label = { Text(stringResource(R.string.settings_v2_report_title_label)) },
        placeholder = {
            Text(
                stringResource(
                    if (kind == FeedbackKind.BUG) R.string.settings_v2_report_title_hint_bug
                    else R.string.settings_v2_report_title_hint_sug
                )
            )
        },
        singleLine = true,
        enabled = !isWorking,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )

    OutlinedTextField(
        value = description,
        onValueChange = { if (it.length <= LynxFeedbackClient.MAX_DESC_LEN) description = it },
        label = { Text(stringResource(R.string.settings_v2_report_desc_label)) },
        placeholder = {
            Text(
                stringResource(
                    if (kind == FeedbackKind.BUG) R.string.settings_v2_report_desc_hint_bug
                    else R.string.settings_v2_report_desc_hint_sug
                )
            )
        },
        minLines = 3,
        maxLines = 6,
        enabled = !isWorking,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )

    OutlinedTextField(
        value = contact,
        onValueChange = { if (it.length <= 120) contact = it },
        label = { Text(stringResource(R.string.settings_v2_report_contact_label)) },
        singleLine = true,
        enabled = !isWorking,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )

    // System info + preview toggle
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isWorking) { includeSysInfo = !includeSysInfo },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_v2_report_include_sys),
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.settings_v2_report_include_sys_sub),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.2.sp
                    )
                }
                Switch(checked = includeSysInfo, onCheckedChange = { includeSysInfo = it }, enabled = !isWorking)
            }
            if (includeSysInfo) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = systemSummary,
                        color = cs.onSurfaceVariant,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f), thickness = 0.6.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isWorking) { attachFullZip = !attachFullZip },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_v2_report_attach_zip),
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = stringResource(R.string.settings_v2_report_attach_zip_sub),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.2.sp,
                        lineHeight = 15.sp
                    )
                }
                Switch(checked = attachFullZip, onCheckedChange = { attachFullZip = it }, enabled = !isWorking)
            }
        }
    }

    // Live progress or result banner
    if (isWorking && progressLabel.isNotBlank()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(text = progressLabel, color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
    }

    statusState?.let { (isErr, msg) ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isErr) cs.errorContainer else cs.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }

    // Primary CTA: Direct Supabase Edge Function (archives JSON + ZIP to Google Drive + optional Telegram notify)
    Button(
        onClick = {
            val validation = LynxFeedbackClient.validateInput(title, description)
            if (validation != null) {
                statusState = true to when (validation) {
                    "title_short" -> errTitleShort
                    "desc_empty" -> errDescEmpty
                    else -> errZipLarge
                }
                return@Button
            }
            if (!edgeConfigured) {
                statusState = true to msgNotCfg
                return@Button
            }
            isWorking = true
            statusState = null
            scope.launch {
                val zipFile = if (attachFullZip) {
                    val created = LogDiagnosticsRepository.buildDiagnosticZip(
                        context = context,
                        includeFullDevicePassport = true,
                        onProgress = { step -> progressLabel = step }
                    )
                    if (created == null) {
                        isWorking = false
                        progressLabel = ""
                        statusState = true to msgZipFailed
                        return@launch
                    }
                    lastZipFile = created
                    created
                } else null

                progressLabel = context.getString(R.string.settings_v2_report_uploading)
                val deviceObj = LynxFeedbackClient.buildDeviceSummaryObject(
                    appVersion = BuildConfig.VERSION_NAME,
                    moduleVersion = moduleVersion,
                    socLabel = chipsetLabel,
                    androidRelease = androidRelease,
                    selinux = selinuxMode,
                    rootManager = rootManagerLabel,
                    daemonRunning = daemonRunning,
                    isSpoofed = isSpoofed,
                    activeProfile = activeProfileLabel
                )
                val result = LynxFeedbackClient.submitToEdge(
                    FeedbackSubmissionPayload(
                        kind = kind,
                        title = title,
                        description = description,
                        contact = contact,
                        socLabel = chipsetLabel,
                        androidRelease = androidRelease,
                        includeSystemInfo = includeSysInfo,
                        deviceInfoJson = deviceObj,
                        diagnosticZip = zipFile
                    )
                )
                isWorking = false
                progressLabel = ""
                when (result) {
                    is FeedbackSubmitResult.Success -> {
                        val tags = buildList {
                            if (result.dbSaved) add("Supabase")
                            if (result.driveUploaded) add("Drive")
                            if (result.telegramSent) add("Telegram")
                        }.joinToString(" + ").ifBlank { "OK" }
                        val msg = context.getString(R.string.settings_v2_report_sent_ok, result.reportId, tags)
                        statusState = false to msg
                        onToastMessage(false, msg)
                        title = ""
                        description = ""
                    }
                    FeedbackSubmitResult.NotConfigured -> {
                        statusState = true to msgNotCfg
                    }
                    is FeedbackSubmitResult.Error -> {
                        val text = when (result.message) {
                            "zip_too_large" -> errZipLarge
                            "title_short" -> errTitleShort
                            "desc_empty" -> errDescEmpty
                            else -> context.getString(R.string.settings_v2_report_send_failed, result.message)
                        }
                        statusState = true to text
                    }
                }
            }
        },
        enabled = !isWorking && edgeConfigured,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.settings_v2_report_send_supabase),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }

    // Secondary channel: GitHub Issues (with real Octocat icon!)
    OutlinedButton(
        onClick = {
            val validation = LynxFeedbackClient.validateInput(title, description)
            if (validation != null) {
                statusState = true to if (validation == "title_short") errTitleShort else errDescEmpty
                return@OutlinedButton
            }
            val url = LynxFeedbackClient.buildGitHubIssueUrl(
                kind = kind,
                title = title,
                description = description,
                systemSummary = systemSummary,
                zipFileName = lastZipFile?.name,
                includeSystemInfo = includeSysInfo
            )
            openExternalUrl(context, url)
        },
        enabled = !isWorking,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_github),
            contentDescription = null,
            colorFilter = ColorFilter.tint(cs.onSurface),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.settings_v2_report_open_github),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface
        )
    }

    // Utility row: Export full .zip & Copy report text
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalButton(
            onClick = {
                isWorking = true
                statusState = null
                scope.launch {
                    val created = LogDiagnosticsRepository.buildDiagnosticZip(
                        context = context,
                        includeFullDevicePassport = true,
                        onProgress = { step -> progressLabel = step }
                    )
                    isWorking = false
                    progressLabel = ""
                    if (created != null) {
                        lastZipFile = created
                        statusState = false to context.getString(R.string.settings_v2_report_zip_ready, created.name)
                        shareDiagnosticZip(context, created)
                    } else {
                        statusState = true to msgZipFailed
                    }
                }
            },
            enabled = !isWorking,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 46.dp)
        ) {
            Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.settings_v2_report_export_zip), fontSize = 12.5.sp, maxLines = 1)
        }

        FilledTonalButton(
            onClick = {
                val text = LynxFeedbackClient.formatPlainReport(
                    kind = kind,
                    title = title,
                    description = description,
                    systemSummary = systemSummary,
                    zipFileName = lastZipFile?.name,
                    includeSystemInfo = includeSysInfo
                )
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Lynx Report", text))
                statusState = false to msgCopied
                onToastMessage(false, msgCopied)
            },
            enabled = !isWorking,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 46.dp)
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.settings_v2_report_copy_text), fontSize = 12.5.sp, maxLines = 1)
        }
    }

    // Subtle Telegram channel badge clarifying server-side forwarding
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_telegram),
            contentDescription = null,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = stringResource(R.string.settings_v2_report_telegram_note),
            color = cs.onSurfaceVariant,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    }
}
