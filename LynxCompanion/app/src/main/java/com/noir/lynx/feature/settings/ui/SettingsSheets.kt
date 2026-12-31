package com.noir.lynx.feature.settings.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RestorePage
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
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
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.designsystem.theme.LynxDisplayScale
import com.noir.lynx.designsystem.theme.LynxMd3Palettes
import com.noir.lynx.designsystem.theme.parseHexColorOrNull
import com.noir.lynx.feature.settings.data.FeedbackCategory
import com.noir.lynx.feature.settings.data.FeedbackDraftStore
import com.noir.lynx.feature.settings.data.FeedbackKind
import com.noir.lynx.feature.settings.data.FeedbackSubmissionPayload
import com.noir.lynx.feature.settings.data.FeedbackSubmitResult
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import com.noir.lynx.feature.system.data.DiagnosticZipResult
import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

internal enum class ActiveSettingsSheet {
    THEME,
    ICON_STYLE,
    SCALE,
    LANGUAGE,
    FEEDBACK,
    EXPORT,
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

@Composable
internal fun IconStyleSheetContent(
    activeStyle: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsRadioRow(
            title = stringResource(R.string.settings_v2_icon_style_neutral),
            subtitle = stringResource(R.string.settings_v2_icon_style_neutral_sub),
            selected = activeStyle != "tonal",
            onClick = { onSelect("neutral") }
        )
        SettingsRadioRow(
            title = stringResource(R.string.settings_v2_icon_style_tonal),
            subtitle = stringResource(R.string.settings_v2_icon_style_tonal_sub),
            selected = activeStyle == "tonal",
            onClick = { onSelect("tonal") }
        )
    }
}

internal fun shareDiagnosticZip(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Lynx Diagnostic Package")
            clipData = ClipData.newRawUri("Lynx Diagnostic", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.settings_v2_export_share_chooser)).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

internal fun formatBytesReadable(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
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
    val isDark = LocalLynxThemeDark.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isDark) cs.surfaceContainerLow else cs.surfaceContainerHigh,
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
    val cardColor = settingsSheetCardColor()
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
                            color = if (selected) cs.primaryContainer else cardColor,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 0.7.dp,
                                if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.36f)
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
        color = if (isCustom) cs.primaryContainer else cardColor,
        border = BorderStroke(
            if (isCustom) 1.5.dp else 0.7.dp,
            if (isCustom) cs.primary else cs.outlineVariant.copy(alpha = 0.36f)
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
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
}

@Composable
internal fun LanguageSheetContent(
    activeTag: String,
    onSelect: (String) -> Unit
) {
    // Only "Follow system" needs an explanation; native language names are self-explanatory.
    val options = listOf(
        Triple("system", stringResource(R.string.settings_v2_lang_system), stringResource(R.string.settings_v2_lang_system_desc)),
        Triple("id", stringResource(R.string.language_indonesian), null),
        Triple("en", stringResource(R.string.settings_v2_lang_en), null)
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
}

@Composable
internal fun FeedbackSheetContent(
    activeStyle: String,
    dualMorph: Boolean,
    onSelectStyle: (String) -> Unit,
    onToggleDualMorph: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPerm = Settings.canDrawOverlays(context)
                hasNotifPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { onToggleDualMorph(!dualMorph) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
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

    if (ModeFeedbackCatalog.isOverlayStyle(activeStyle) && !hasOverlayPerm) {
        Spacer(Modifier.height(10.dp))
        com.noir.lynx.designsystem.profile.FeedbackPermissionBanner(
            message = "Izin 'Tampil di Atas Aplikasi Lain' diperlukan agar pil melayang tampil saat berpindah profil.",
            actionLabel = "Izinkan",
            onAction = {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                runCatching { context.startActivity(intent) }
            }
        )
    } else if (activeStyle == ModeFeedbackCatalog.STYLE_STATUS_BAR && !hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Spacer(Modifier.height(10.dp))
        com.noir.lynx.designsystem.profile.FeedbackPermissionBanner(
            message = "Izin notifikasi Android 13+ diperlukan agar notifikasi bilah status dapat ditampilkan.",
            actionLabel = "Izinkan",
            onAction = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        )
    }
}

@Composable
internal fun ExportProgressSheetContent(
    isRunning: Boolean,
    progressFraction: Float,
    currentStep: Int,
    totalSteps: Int,
    statusLabel: String,
    result: DiagnosticZipResult?,
    errorMessage: String?,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    onPathCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val safeColor = if (isDark) sem.safe else sem.onSafeContainer
    val pct = (progressFraction.coerceIn(0f, 1f) * 100f).roundToInt()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                isRunning -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = statusLabel.ifBlank { stringResource(R.string.settings_v2_row_export_busy) },
                            color = cs.onSurface,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 10.dp)
                        )
                        Text(
                            text = "$pct%",
                            color = cs.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0.03f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape),
                        strokeCap = StrokeCap.Round
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_v2_export_dest_hint),
                            color = cs.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                        if (totalSteps > 0) {
                            Text(
                                text = "$currentStep / $totalSteps",
                                color = cs.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_v2_export_manual_upload_hint),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }

                result != null -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = safeColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_v2_export_done_title),
                                color = cs.onSurface,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(
                                    R.string.settings_v2_export_done_meta,
                                    formatBytesReadable(result.sizeBytes),
                                    result.entryCount
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = settingsControlTrackColor(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_v2_export_saved_label),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = result.displayLocation,
                                    color = cs.onSurface,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(
                            R.string.settings_v2_export_manual_upload_done,
                            result.displayLocation
                        ),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.8.sp,
                        lineHeight = 16.5.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { shareDiagnosticZip(context, result.cacheFile) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_v2_export_share_btn), fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Lynx Archive Path", result.displayLocation))
                                onPathCopied(result.displayLocation)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.heightIn(min = 46.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_v2_export_copy_path))
                        }
                    }

                    OutlinedButton(
                        onClick = onDone,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text(stringResource(R.string.settings_v2_done))
                    }
                }

                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = cs.error,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = errorMessage ?: stringResource(R.string.settings_v2_report_zip_failed),
                            color = cs.error,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_v2_retry))
                    }
                }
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
            color = settingsSheetCardColor(),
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
            color = cs.errorContainer.copy(alpha = 0.55f),
            border = BorderStroke(0.7.dp, cs.error.copy(alpha = 0.25f)),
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
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val safeColor = if (isDark) sem.safe else sem.onSafeContainer
    val cardColor = settingsSheetCardColor()
    val statusColor = if (daemonRunning) safeColor else cs.error

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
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
        color = cardColor,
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
                valueColor = if (isRootGranted) safeColor else cs.error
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
                valueColor = if (selinuxMode.equals("Enforcing", true)) safeColor else cs.tertiary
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
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            DonateProviderRow(
                iconRes = R.drawable.ic_kofi,
                badgeBg = Color(0xFF23272F),
                title = "Ko-fi",
                subtitle = "ko-fi.com/zy0x_noir",
                onClick = { openExternalUrl(context, LynxFeedbackClient.DONATE_KOFI_URL) }
            )
            SettingsInsetDivider(fullWidth = false)
            DonateProviderRow(
                iconRes = R.drawable.ic_saweria,
                badgeBg = Color(0xFF2E2314),
                title = "Saweria",
                subtitle = "saweria.co/zy0x",
                onClick = { openExternalUrl(context, LynxFeedbackClient.DONATE_SAWERIA_URL) }
            )
            SettingsInsetDivider(fullWidth = false)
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

    // Each mode keeps an isolated draft with smart defaults (Bug: info+ZIP ON, Idea: both OFF).
    val kind = FeedbackDraftStore.kind
    val draft = FeedbackDraftStore.draftFor(kind)
    val title = draft.title
    val description = draft.description
    val contact = draft.contact
    val selectedCategory = draft.category
    val includeSysInfo = draft.includeSysInfo
    val attachFullZip = draft.attachFullZip
    val availableCategories = remember(kind) { FeedbackCategory.forKind(kind) }

    fun categoryLabelFor(cat: FeedbackCategory, ctx: Context): String = when (cat) {
        FeedbackCategory.BATTERY -> ctx.getString(R.string.settings_v2_cat_battery)
        FeedbackCategory.PERFORMANCE -> ctx.getString(R.string.settings_v2_cat_performance)
        FeedbackCategory.HUD -> ctx.getString(R.string.settings_v2_cat_hud)
        FeedbackCategory.THERMAL -> ctx.getString(R.string.settings_v2_cat_thermal)
        FeedbackCategory.FEATURE -> ctx.getString(R.string.settings_v2_cat_feature)
        FeedbackCategory.UI -> ctx.getString(R.string.settings_v2_cat_ui)
        FeedbackCategory.OTHER -> ctx.getString(R.string.settings_v2_cat_other)
    }
    val selectedCategoryLabel = selectedCategory?.let { categoryLabelFor(it, context) }

    var isWorking by remember { mutableStateOf(false) }
    var progressFrac by remember { mutableFloatStateOf(0f) }
    var progressLabel by remember { mutableStateOf("") }
    var progressPurposeGithub by remember { mutableStateOf(false) }
    var statusState by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showFallbackChannels by remember { mutableStateOf(false) }
    var pendingGithubUrl by remember { mutableStateOf<String?>(null) }
    var pendingGithubZipPath by remember { mutableStateOf<String?>(null) }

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

    val errTitleShort = stringResource(R.string.settings_v2_report_err_title)
    val errDescEmpty = stringResource(R.string.settings_v2_report_err_desc)
    val errZipLarge = stringResource(R.string.settings_v2_report_err_zip_large)
    val msgServerBusy = stringResource(R.string.settings_v2_report_server_busy)
    val msgZipFailed = stringResource(R.string.settings_v2_report_zip_failed)

    // Segmented Bug / Suggestion selector with calm semantic tint
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = settingsSheetCardColor(),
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
                val activeBg = if (k == FeedbackKind.BUG) cs.errorContainer else cs.primaryContainer
                val activeFg = if (k == FeedbackKind.BUG) cs.onErrorContainer else cs.onPrimaryContainer
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (sel) activeBg else Color.Transparent)
                        .clickable(enabled = !isWorking) {
                            FeedbackDraftStore.kind = k
                            statusState = null
                            pendingGithubUrl = null
                            pendingGithubZipPath = null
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
                            tint = if (sel) activeFg else cs.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = pair.second,
                            color = if (sel) activeFg else cs.onSurfaceVariant,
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

    // Optional 1-row category chips (tap again to clear)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.settings_v2_cat_label_optional),
            color = cs.onSurfaceVariant,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 2.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            availableCategories.forEach { cat ->
                val isCatSel = selectedCategory == cat
                val chipBg = when {
                    isCatSel && kind == FeedbackKind.BUG -> cs.errorContainer
                    isCatSel -> cs.primaryContainer
                    else -> settingsSheetCardColor()
                }
                val chipFg = when {
                    isCatSel && kind == FeedbackKind.BUG -> cs.onErrorContainer
                    isCatSel -> cs.onPrimaryContainer
                    else -> cs.onSurfaceVariant
                }
                Surface(
                    onClick = {
                        if (!isWorking) {
                            draft.category = if (isCatSel) null else cat
                        }
                    },
                    shape = RoundedCornerShape(11.dp),
                    color = chipBg,
                    border = BorderStroke(
                        if (isCatSel) 1.dp else 0.7.dp,
                        when {
                            isCatSel && kind == FeedbackKind.BUG -> cs.error.copy(alpha = 0.45f)
                            isCatSel -> cs.primary.copy(alpha = 0.45f)
                            else -> cs.outlineVariant.copy(alpha = 0.45f)
                        }
                    ),
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = categoryLabelFor(cat, context),
                            color = chipFg,
                            fontSize = 12.sp,
                            fontWeight = if (isCatSel) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    OutlinedTextField(
        value = title,
        onValueChange = { if (it.length <= LynxFeedbackClient.MAX_TITLE_LEN) draft.title = it },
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
        onValueChange = { if (it.length <= LynxFeedbackClient.MAX_DESC_LEN) draft.description = it },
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
        onValueChange = { if (it.length <= 120) draft.contact = it },
        label = { Text(stringResource(R.string.settings_v2_report_contact_label)) },
        singleLine = true,
        enabled = !isWorking,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )

    // System summary & optional full diagnostic archive toggles
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isWorking) { draft.includeSysInfo = !includeSysInfo },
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
                Switch(
                    checked = includeSysInfo,
                    onCheckedChange = { draft.includeSysInfo = it },
                    enabled = !isWorking
                )
            }
            if (includeSysInfo) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = settingsControlTrackColor(),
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
                    .clickable(enabled = !isWorking) { draft.attachFullZip = !attachFullZip },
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
                Switch(
                    checked = attachFullZip,
                    onCheckedChange = { draft.attachFullZip = it },
                    enabled = !isWorking
                )
            }
        }
    }

    // Inline determinate progress bar during ZIP build or upload
    if (isWorking) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = settingsSheetCardColor(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = progressLabel.ifBlank { stringResource(R.string.settings_v2_report_uploading) },
                        color = cs.onSurface,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Text(
                        text = "${(progressFrac.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        color = cs.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                LinearProgressIndicator(
                    progress = { progressFrac.coerceIn(0.04f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                    strokeCap = StrokeCap.Round
                )
                if (progressPurposeGithub || attachFullZip) {
                    Text(
                        text = stringResource(R.string.settings_v2_report_progress_manual_hint),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.2.sp,
                        lineHeight = 15.5.sp
                    )
                }
            }
        }
    }

    // Pinned handoff card when diagnostic ZIP for GitHub Issues finishes building
    if (pendingGithubUrl != null && pendingGithubZipPath != null && !isWorking) {
        val ghUrl = pendingGithubUrl!!
        val zipPath = pendingGithubZipPath!!
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.primaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(0.8.dp, cs.primary.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_v2_report_github_ready_title),
                        color = cs.onPrimaryContainer,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = stringResource(R.string.settings_v2_report_github_manual_steps),
                    color = cs.onPrimaryContainer.copy(alpha = 0.90f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = zipPath,
                        color = cs.onSurface,
                        fontSize = 11.2.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { openExternalUrl(context, ghUrl) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_github),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(cs.onPrimary),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_v2_report_open_github_now),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Lynx Archive Path", zipPath))
                            onToastMessage(false, context.getString(R.string.settings_v2_export_path_copied, zipPath))
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(stringResource(R.string.settings_v2_export_copy_path), fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }

    statusState?.let { (isErr, msg) ->
        Surface(
            shape = RoundedCornerShape(14.dp),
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

    // Primary submit action — never exposes backend names or setup instructions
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
            if (!LynxFeedbackClient.isEdgeConfigured) {
                // Keep all draft fields untouched and offer direct fallback channels.
                showFallbackChannels = true
                statusState = true to msgServerBusy
                return@Button
            }
            isWorking = true
            progressPurposeGithub = false
            progressFrac = 0.04f
            statusState = null
            showFallbackChannels = false
            pendingGithubUrl = null
            pendingGithubZipPath = null
            scope.launch {
                val zipResult = if (attachFullZip) {
                    val created = LogDiagnosticsRepository.buildDiagnosticZipDetailed(
                        context = context,
                        includeFullDevicePassport = true,
                        mirrorToDownloads = true,
                        onProgress = { frac, _, _, stepLabel ->
                            progressFrac = frac * 0.72f
                            progressLabel = stepLabel
                        }
                    )
                    if (created == null) {
                        isWorking = false
                        progressLabel = ""
                        showFallbackChannels = true
                        statusState = true to msgServerBusy
                        return@launch
                    }
                    draft.lastZipDisplayPath = created.displayLocation
                    draft.lastZipFileName = created.cacheFile.name
                    created
                } else null

                progressFrac = 0.85f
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
                        category = selectedCategory?.wireValue.orEmpty(),
                        contact = contact,
                        socLabel = chipsetLabel,
                        androidRelease = androidRelease,
                        includeSystemInfo = includeSysInfo,
                        deviceInfoJson = deviceObj,
                        diagnosticZip = zipResult?.cacheFile
                    )
                )
                isWorking = false
                progressFrac = 1f
                progressLabel = ""
                when (result) {
                    is FeedbackSubmitResult.Success -> {
                        val msg = context.getString(R.string.settings_v2_report_sent_ok, result.reportId)
                        statusState = false to msg
                        showFallbackChannels = false
                        onToastMessage(false, msg)
                        FeedbackDraftStore.clearAfterSubmit(kind)
                    }
                    FeedbackSubmitResult.NotConfigured -> {
                        showFallbackChannels = true
                        statusState = true to msgServerBusy
                    }
                    is FeedbackSubmitResult.Error -> {
                        val text = when (result.message) {
                            "zip_too_large" -> errZipLarge
                            "title_short" -> errTitleShort
                            "desc_empty" -> errDescEmpty
                            else -> {
                                showFallbackChannels = true
                                msgServerBusy
                            }
                        }
                        statusState = true to text
                    }
                }
            }
        },
        enabled = !isWorking,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.settings_v2_report_send),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }

    // Fallback channels: GitHub Issues (auto-prepares ZIP in /sdcard/Lynx/logs/ + explicit manual attach steps) & Telegram Chat
    OutlinedButton(
        onClick = {
            val validation = LynxFeedbackClient.validateInput(title, description)
            if (validation != null) {
                statusState = true to if (validation == "title_short") errTitleShort else errDescEmpty
                return@OutlinedButton
            }
            if (!attachFullZip) {
                val url = LynxFeedbackClient.buildGitHubIssueUrl(
                    kind = kind,
                    title = title,
                    description = description,
                    systemSummary = systemSummary,
                    zipFileName = null,
                    includeSystemInfo = includeSysInfo,
                    categoryLabel = selectedCategoryLabel,
                    english = isEn
                )
                openExternalUrl(context, url)
                return@OutlinedButton
            }
            isWorking = true
            progressPurposeGithub = true
            progressFrac = 0.05f
            statusState = null
            pendingGithubUrl = null
            pendingGithubZipPath = null
            scope.launch {
                val created = LogDiagnosticsRepository.buildDiagnosticZipDetailed(
                    context = context,
                    includeFullDevicePassport = true,
                    mirrorToDownloads = true,
                    onProgress = { frac, _, _, stepLabel ->
                        progressFrac = frac
                        progressLabel = stepLabel
                    }
                )
                isWorking = false
                progressPurposeGithub = false
                progressLabel = ""
                val url = LynxFeedbackClient.buildGitHubIssueUrl(
                    kind = kind,
                    title = title,
                    description = description,
                    systemSummary = systemSummary,
                    zipFileName = created?.cacheFile?.name,
                    includeSystemInfo = includeSysInfo,
                    categoryLabel = selectedCategoryLabel,
                    english = isEn
                )
                if (created != null) {
                    draft.lastZipDisplayPath = created.displayLocation
                    draft.lastZipFileName = created.cacheFile.name
                    pendingGithubUrl = url
                    pendingGithubZipPath = created.displayLocation
                    statusState = null
                } else {
                    statusState = true to msgZipFailed
                    openExternalUrl(context, url)
                }
            }
        },
        enabled = !isWorking,
        border = if (showFallbackChannels) BorderStroke(1.2.dp, cs.primary) else BorderStroke(1.dp, cs.outline),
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

    OutlinedButton(
        onClick = {
            if (title.isNotBlank() || description.isNotBlank()) {
                val plain = LynxFeedbackClient.formatPlainReport(
                    kind = kind,
                    title = title,
                    description = description,
                    systemSummary = systemSummary,
                    zipFileName = draft.lastZipDisplayPath,
                    includeSystemInfo = includeSysInfo,
                    categoryLabel = selectedCategoryLabel,
                    english = isEn
                )
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Lynx Report", plain))
                val notice = if (draft.lastZipDisplayPath != null) {
                    context.getString(
                        R.string.settings_v2_report_telegram_copied_zip,
                        draft.lastZipDisplayPath.orEmpty()
                    )
                } else {
                    context.getString(R.string.settings_v2_report_telegram_copied)
                }
                statusState = false to notice
            }
            openExternalUrl(context, LynxFeedbackClient.TELEGRAM_SUPPORT_URL)
        },
        enabled = !isWorking,
        border = if (showFallbackChannels) BorderStroke(1.2.dp, Color(0xFF26A5E4)) else BorderStroke(1.dp, cs.outline),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_telegram),
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.settings_v2_report_chat_telegram),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface
        )
    }
}
