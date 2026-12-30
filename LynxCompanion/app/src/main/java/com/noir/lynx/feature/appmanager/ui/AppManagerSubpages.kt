package com.noir.lynx.feature.appmanager.ui

import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.apps.CoreAppInfo
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxLivePulseDot
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSmoothProgressBar
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.data.AppManagerRepository
import com.noir.lynx.feature.appmanager.model.ApkExportProgress
import com.noir.lynx.feature.appmanager.model.AppOpKey
import com.noir.lynx.feature.appmanager.model.AppOpMode
import com.noir.lynx.feature.appmanager.model.AppOpsEntry
import com.noir.lynx.feature.appmanager.model.BackgroundAppEntry
import com.noir.lynx.feature.appmanager.model.ExtensionHandlerEntry
import com.noir.lynx.feature.appmanager.model.FreezeListItem
import com.noir.lynx.feature.appmanager.model.FreezeListPayload
import com.noir.lynx.feature.appmanager.model.StandbyBucket
import com.noir.lynx.feature.appmanager.model.StartupAppEntry
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.AppIconLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

// ═════════════════════════════════════════════════════════════════════════════
// Shared Internal Helpers & Design Primitives
// ═════════════════════════════════════════════════════════════════════════════

internal enum class AmTone { NEUTRAL, PRIMARY, OK, WARN, ERR }

internal fun amL(en: Boolean, id: String, eng: String): String = if (en) eng else id

private fun formatApkSize(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

private fun formatApkButtonMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.1f GB", mb / 1024.0)
    } else {
        "${mb.roundToInt()} MB"
    }
}

private fun groupItemShape(index: Int, lastIndex: Int): Shape = when {
    lastIndex <= 0 -> RoundedCornerShape(20.dp)
    index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
    index == lastIndex -> RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    else -> RoundedCornerShape(0.dp)
}

@Composable
private fun rememberGroupCardColor(): Color {
    val isDark = LocalLynxThemeDark.current
    val cs = MaterialTheme.colorScheme
    return if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest
}

@Composable
private fun rememberDelayedLoading(isLoading: Boolean, isEmpty: Boolean, delayMs: Long = 180L): Boolean {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading, isEmpty) {
        if (isLoading && isEmpty) {
            delay(delayMs)
            visible = true
        } else {
            visible = false
        }
    }
    return visible && isLoading && isEmpty
}

@Composable
private fun PreloadAppIcons(packages: List<String>) {
    val context = LocalContext.current
    val key = remember(packages) { packages.take(36) }
    LaunchedEffect(key) {
        if (key.isNotEmpty()) {
            AppIconLoader.preload(context, key)
        }
    }
}

@Composable
private fun AmRefreshIconButton(
    isRefreshing: Boolean,
    enabled: Boolean = true,
    contentDescription: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val angle = if (isRefreshing) {
        val tr = rememberInfiniteTransition(label = "am_refresh_spin")
        tr.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "am_refresh_angle"
        ).value
    } else 0f

    IconButton(
        onClick = onClick,
        enabled = enabled && !isRefreshing,
        modifier = Modifier.size(48.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = contentDescription,
            tint = if (isRefreshing) cs.primary else cs.onSurfaceVariant,
            modifier = Modifier
                .size(20.dp)
                .rotate(angle)
        )
    }
}

@Composable
private fun AmBanner(
    text: String,
    tone: AmTone,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current

    val bg = when (tone) {
        AmTone.PRIMARY -> cs.primaryContainer.copy(alpha = if (isDark) 0.50f else 0.72f)
        AmTone.WARN -> sem.warnContainer.copy(alpha = if (isDark) 0.36f else 0.85f)
        AmTone.ERR -> cs.errorContainer.copy(alpha = if (isDark) 0.65f else 0.90f)
        AmTone.OK -> sem.safeContainer.copy(alpha = if (isDark) 0.38f else 0.82f)
        AmTone.NEUTRAL -> settingsControlTrackColor()
    }
    val fg = when (tone) {
        AmTone.PRIMARY -> cs.onPrimaryContainer
        AmTone.WARN -> if (isDark) sem.warn else sem.onWarnContainer
        AmTone.ERR -> cs.onErrorContainer
        AmTone.OK -> if (isDark) sem.safe else sem.onSafeContainer
        AmTone.NEUTRAL -> cs.onSurfaceVariant
    }
    val border = when (tone) {
        AmTone.PRIMARY -> BorderStroke(0.7.dp, cs.primary.copy(alpha = 0.28f))
        AmTone.WARN -> BorderStroke(0.7.dp, sem.warn.copy(alpha = 0.28f))
        AmTone.ERR -> BorderStroke(0.7.dp, cs.error.copy(alpha = 0.28f))
        AmTone.OK -> BorderStroke(0.7.dp, sem.safe.copy(alpha = 0.28f))
        AmTone.NEUTRAL -> null
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = border,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(17.dp)
                )
                Text(
                    text = text,
                    color = fg.copy(alpha = 0.94f),
                    fontSize = 11.6.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onAction,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            color = fg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AmPill(
    text: String,
    tone: AmTone,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current

    val bg = when (tone) {
        AmTone.OK -> sem.safe.copy(alpha = 0.16f)
        AmTone.WARN -> sem.warnContainer.copy(alpha = if (isDark) 0.44f else 0.85f)
        AmTone.ERR -> cs.errorContainer.copy(alpha = if (isDark) 0.78f else 0.95f)
        AmTone.PRIMARY -> cs.primaryContainer
        AmTone.NEUTRAL -> settingsControlTrackColor()
    }
    val fg = when (tone) {
        AmTone.OK -> sem.safe
        AmTone.WARN -> if (isDark) sem.warn else sem.onWarnContainer
        AmTone.ERR -> if (isDark) cs.error else Color(0xFFB3261E)
        AmTone.PRIMARY -> cs.onPrimaryContainer
        AmTone.NEUTRAL -> cs.onSurfaceVariant
    }

    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(11.dp)
                )
            }
            Text(
                text = text,
                color = fg,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AmAppAvatar(
    packageName: String,
    size: Dp = 34.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(settingsControlTrackColor()),
        contentAlignment = Alignment.Center
    ) {
        AppIconImage(
            packageName = packageName,
            modifier = Modifier
                .size(size)
                .clip(shape)
        )
    }
}

@Composable
private fun AmSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    clearContentDescription: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val borderColor = if (focused) cs.primary else cs.outlineVariant.copy(alpha = 0.45f)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = rememberGroupCardColor(),
        border = BorderStroke(if (focused) 1.dp else 0.8.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = if (focused) cs.primary else cs.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(9.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = cs.onSurfaceVariant.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(cs.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = clearContentDescription,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

@Composable
private fun <T> AmChipStrip(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val cardColor = rememberGroupCardColor()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .guardParentPagerSwipe()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { (key, label) ->
            val isSel = key == selected
            val bg by animateColorAsState(
                targetValue = if (isSel) cs.primaryContainer.copy(alpha = 0.82f) else cardColor,
                animationSpec = tween(160),
                label = "am_chip_bg"
            )
            val border = if (isSel) cs.primary else cs.outlineVariant.copy(alpha = 0.45f)
            val fg = if (isSel) cs.onPrimaryContainer else cs.onSurfaceVariant

            Surface(
                onClick = { onSelect(key) },
                shape = RoundedCornerShape(10.dp),
                color = bg,
                border = BorderStroke(0.8.dp, border),
                modifier = Modifier.heightIn(min = 40.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        color = fg,
                        fontSize = 11.8.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AmEmptyBox(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = settingsControlTrackColor(),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.5.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        )
    }
}

@Composable
private fun AmLoadingPlaceholder(
    title: String,
    progress: Float? = null,
    rowCount: Int = 6,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LynxProgressCard(
            title = title,
            progress = progress
        )
        LynxSkeletonList(rowCount = rowCount, showIcon = true)
    }
}

@Composable
private fun AmRadioRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    badge: String? = null,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) cs.primaryContainer.copy(alpha = 0.44f) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            modifier = Modifier.size(22.dp)
        )
        if (leading != null) {
            leading()
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.5f),
                fontSize = 13.6.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontFamily = if (subtitle.contains('.')) FontFamily.Monospace else FontFamily.Default,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            AmPill(text = badge, tone = AmTone.OK)
        }
    }
}

@Composable
private fun AmKvRow(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = cs.onSurfaceVariant,
            fontSize = 12.2.sp,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            color = cs.onSurface,
            fontSize = 11.8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AmAppSummaryCard(
    pkg: String,
    label: String,
    isProtected: Boolean,
    en: Boolean,
    iconSize: Dp = 40.dp
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = settingsSheetCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AmAppAvatar(packageName = pkg, size = iconSize)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    color = cs.onSurface,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = pkg,
                    color = cs.onSurfaceVariant,
                    fontSize = 10.8.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isProtected) {
                AmPill(
                    text = amL(en, "Inti", "Core"),
                    tone = AmTone.PRIMARY,
                    leadingIcon = Icons.Rounded.Lock
                )
            }
        }
    }
}

@Composable
private fun AmSegmentedTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val cardColor = rememberGroupCardColor()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = settingsControlTrackColor(),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            labels.forEachIndexed { idx, label ->
                val active = idx == selectedIndex
                val bg by animateColorAsState(
                    targetValue = if (active) cardColor else Color.Transparent,
                    animationSpec = tween(160),
                    label = "am_tab_bg"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(bg)
                        .clickable(
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(idx) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) cs.onSurface else cs.onSurfaceVariant,
                        fontSize = 12.2.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AmGroupItemSurface(
    index: Int,
    lastIndex: Int,
    dividerStartPadding: Dp = 64.dp,
    content: @Composable () -> Unit
) {
    val isDark = LocalLynxThemeDark.current
    val cs = MaterialTheme.colorScheme
    val shape = groupItemShape(index, lastIndex)
    Surface(
        shape = shape,
        color = rememberGroupCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (index > 0) {
                SettingsInsetDivider(startPadding = dividerStartPadding)
            }
            content()
        }
    }
    if (!isDark && index == lastIndex) {
        // Subtle grounding space at end of grouped block in light mode
        Spacer(Modifier.height(1.dp))
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 1. Aplikasi default (Peran sistem | Ekstensi & tautan)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
internal fun DefaultsSubpage(
    sessionCache: AppManagerSessionCache,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var roles by remember { mutableStateOf(sessionCache.roles) }
    var exts by remember { mutableStateOf(sessionCache.extensions) }
    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var activeRole by remember { mutableStateOf<SystemRoleEntry?>(null) }
    var activeExt by remember { mutableStateOf<ExtensionHandlerEntry?>(null) }
    var showRoleFallbackHint by remember { mutableStateOf(false) }
    val isAndroid12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun loadDefaults(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scope.launch {
            val loadedRoles = AppManagerRepository.loadDefaultRoles(context, forceCatalogRefresh = force)
            val loadedExts = AppManagerRepository.loadExtensionHandlers(context)
            roles = loadedRoles
            exts = loadedExts
            sessionCache.roles = loadedRoles
            sessionCache.extensions = loadedExts
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadDefaults(force = false)
    }

    BackHandler(enabled = activeRole == null && activeExt == null) {
        onBack()
    }

    val preloadPkgs = remember(roles, exts) {
        buildList {
            roles?.forEach { r ->
                r.currentPackage?.let(::add)
                addAll(r.candidatePackages.take(3))
            }
            exts?.forEach { e ->
                e.currentPackage?.let(::add)
            }
        }.distinct()
    }
    PreloadAppIcons(preloadPkgs)

    val showRolesSkeleton = rememberDelayedLoading(isLoading, roles == null)
    val showExtsSkeleton = rememberDelayedLoading(isLoading, exts == null)

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Aplikasi default", "Default apps"),
            subtitle = amL(en, "Peran sistem & ekstensi berkas", "System roles & file extensions"),
            onBack = onBack,
            backContentDescription = amL(en, "Kembali", "Back"),
            categoryIcon = Icons.Rounded.Link,
            categoryAccent = cs.primary,
            actions = {
                AmRefreshIconButton(
                    isRefreshing = isLoading,
                    enabled = !isMutating,
                    contentDescription = amL(en, "Segarkan", "Refresh"),
                    onClick = {
                        loadDefaults(force = true)
                        Toast.makeText(
                            context,
                            amL(en, "Memperbarui aplikasi default…", "Refreshing default apps…"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
        )
        LynxIndeterminateStrip(visible = (isLoading && roles != null) || isMutating)

        LynxTabPager(
            pageCount = 2,
            selectedPage = selectedTab,
            onPageSelected = { selectedTab = it },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            tabRow = { curPage, onSelectPage ->
                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp)) {
                    AmSegmentedTabs(
                        labels = listOf(
                            amL(en, "Peran sistem", "System roles"),
                            amL(en, "Ekstensi & tautan", "Extensions & links")
                        ),
                        selectedIndex = curPage,
                        onSelect = onSelectPage
                    )
                }
            }
        ) { page ->
            val pullEnabled = activeRole == null && activeExt == null && !isMutating
            LynxPullToRefreshBox(
                isRefreshing = isLoading && roles != null,
                onRefresh = { loadDefaults(force = true) },
                enabled = pullEnabled,
                modifier = Modifier.fillMaxSize()
            ) {
                if (page == 0) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val list = roles
                        if (list == null) {
                            if (showRolesSkeleton) {
                                item(key = "roles_skel") {
                                    AmLoadingPlaceholder(
                                        title = amL(en, "Memuat peran sistem…", "Loading system roles…"),
                                        rowCount = 6
                                    )
                                }
                            }
                        } else {
                            item(key = "roles_card") {
                                SettingsGroupCard {
                                    list.forEachIndexed { idx, role ->
                                        if (idx > 0) SettingsInsetDivider(startPadding = 64.dp)
                                        val appLabel = role.currentPackage?.let { LynxAppCatalog.getLabel(context, it) }
                                        val optsText = if (role.candidatePackages.size > 1) {
                                            amL(en, "${role.candidatePackages.size} opsi", "${role.candidatePackages.size} options")
                                        } else {
                                            amL(en, "Tunggal", "Only 1")
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 58.dp)
                                                .clickable(enabled = role.isSupported && !isMutating, role = Role.Button) {
                                                    showRoleFallbackHint = false
                                                    activeRole = role
                                                }
                                                .padding(horizontal = 15.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(13.dp)
                                        ) {
                                            AmAppAvatar(packageName = role.currentPackage.orEmpty(), size = 34.dp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (en) role.labelEn else role.labelId,
                                                    color = cs.onSurface,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = appLabel ?: amL(en, "Belum dipilih", "Not set"),
                                                    color = cs.onSurfaceVariant,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = optsText,
                                                color = if (appLabel == null) sem.warn else cs.onSurfaceVariant,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "roles_info") {
                                AmBanner(
                                    text = amL(
                                        en,
                                        "Mengubah peran sistem memakai pengelola peran bawaan Android tanpa menghapus data aplikasi.",
                                        "Changing system roles uses Android's built-in role manager without clearing app data."
                                    ),
                                    tone = AmTone.NEUTRAL,
                                    icon = Icons.Rounded.Info
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isAndroid12Plus) {
                            item(key = "a12_banner") {
                                AmBanner(
                                    text = amL(
                                        en,
                                        "Pada Android 12+, tautan web terverifikasi diatur lewat Buka secara default untuk mencegah bentrok domain.",
                                        "On Android 12+, verified web links use Open by default to avoid domain conflicts."
                                    ),
                                    tone = AmTone.PRIMARY,
                                    icon = Icons.Rounded.Info,
                                    actionLabel = amL(en, "Setelan default", "Default settings"),
                                    onAction = { AppManagerRepository.openSystemDefaultSettings(context) }
                                )
                            }
                        }
                        val list = exts
                        if (list == null) {
                            if (showExtsSkeleton) {
                                item(key = "exts_skel") {
                                    AmLoadingPlaceholder(
                                        title = amL(en, "Memuat ekstensi & tautan…", "Loading extensions & links…"),
                                        rowCount = 6
                                    )
                                }
                            }
                        } else {
                            item(key = "exts_card") {
                                SettingsGroupCard {
                                    list.forEachIndexed { idx, ext ->
                                        if (idx > 0) SettingsInsetDivider(startPadding = 64.dp)
                                        val appLabel = ext.currentPackage?.let { LynxAppCatalog.getLabel(context, it) }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 58.dp)
                                                .clickable(enabled = !isMutating, role = Role.Button) {
                                                    activeExt = ext
                                                }
                                                .padding(horizontal = 15.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(13.dp)
                                        ) {
                                            if (ext.currentPackage != null) {
                                                AmAppAvatar(packageName = ext.currentPackage, size = 34.dp)
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(settingsControlTrackColor()),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                                        contentDescription = null,
                                                        tint = cs.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = ext.displayExt,
                                                        color = cs.onSurface,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (ext.isWebAppLink && isAndroid12Plus) {
                                                        AmPill(text = "App Links", tone = AmTone.PRIMARY)
                                                    }
                                                }
                                                Text(
                                                    text = "${appLabel ?: amL(en, "Selalu tanyakan", "Always ask")} · ${ext.mimeOrScheme}",
                                                    color = cs.onSurfaceVariant,
                                                    fontSize = 11.6.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                                modifier = Modifier.size(18.dp)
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

    // Role picker bottom sheet
    activeRole?.let { role ->
        LynxModalBottomSheet(
            title = if (en) role.labelEn else role.labelId,
            subtitle = amL(en, "Pilih aplikasi default", "Choose default app"),
            onDismiss = { activeRole = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        role.candidatePackages.forEach { pkg ->
                            val selected = role.currentPackage == pkg
                            AmRadioRow(
                                title = LynxAppCatalog.getLabel(context, pkg),
                                subtitle = pkg,
                                selected = selected,
                                enabled = !isMutating,
                                leading = { AmAppAvatar(packageName = pkg, size = 30.dp) },
                                badge = if (selected) amL(en, "Aktif", "Active") else null,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isMutating = true
                                    scope.launch {
                                        val res = AppManagerRepository.setDefaultRole(role, pkg)
                                        isMutating = false
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                        if (res.ok) {
                                            activeRole = null
                                            loadDefaults(force = false)
                                        } else {
                                            showRoleFallbackHint = true
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                if (role.candidatePackages.size <= 1) {
                    Text(
                        text = amL(
                            en,
                            "Hanya satu aplikasi yang mendukung peran ini di perangkat.",
                            "Only one installed app supports this role."
                        ),
                        color = cs.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                if (showRoleFallbackHint || role.roleName == null) {
                    FilledTonalButton(
                        onClick = {
                            activeRole = null
                            AppManagerRepository.openSystemDefaultSettings(context, role.currentPackage)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(amL(en, "Buka setelan default sistem", "Open system default settings"))
                    }
                }
                TextButton(
                    onClick = { activeRole = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(amL(en, "Tutup", "Close"), color = cs.onSurfaceVariant)
                }
            }
        }
    }

    // Extension / link handler bottom sheet
    activeExt?.let { ext ->
        LynxModalBottomSheet(
            title = ext.displayExt,
            subtitle = ext.mimeOrScheme,
            onDismiss = { activeExt = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        AmRadioRow(
                            title = amL(en, "Selalu tanyakan", "Always ask"),
                            subtitle = amL(en, "Reset pilihan bawaan untuk tipe ini", "Clear default handler for this type"),
                            selected = ext.currentPackage == null,
                            enabled = !isMutating,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val targetPkg = ext.currentPackage
                                if (ext.isWebAppLink && targetPkg != null) {
                                    isMutating = true
                                    scope.launch {
                                        val res = AppManagerRepository.setBrowserOrAppLinkHandler(targetPkg, false)
                                        isMutating = false
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                        if (res.ok) {
                                            activeExt = null
                                            loadDefaults(force = false)
                                        } else {
                                            activeExt = null
                                            AppManagerRepository.openSystemDefaultSettings(context, targetPkg)
                                        }
                                    }
                                } else {
                                    activeExt = null
                                    AppManagerRepository.openSystemDefaultSettings(context, targetPkg)
                                    Toast.makeText(
                                        context,
                                        amL(en, "Bersihkan pilihan bawaan lewat halaman sistem Android.", "Clear defaults in Android system settings."),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                        ext.candidatePackages.forEach { pkg ->
                            val selected = ext.currentPackage == pkg
                            AmRadioRow(
                                title = LynxAppCatalog.getLabel(context, pkg),
                                subtitle = pkg,
                                selected = selected,
                                enabled = !isMutating,
                                leading = { AmAppAvatar(packageName = pkg, size = 30.dp) },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (ext.isWebAppLink) {
                                        isMutating = true
                                        scope.launch {
                                            val res = AppManagerRepository.setBrowserOrAppLinkHandler(pkg, true)
                                            isMutating = false
                                            Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                            activeExt = null
                                            if (res.ok) loadDefaults(force = false)
                                            else AppManagerRepository.openSystemDefaultSettings(context, pkg)
                                        }
                                    } else {
                                        activeExt = null
                                        AppManagerRepository.openSystemDefaultSettings(context, pkg)
                                        Toast.makeText(
                                            context,
                                            amL(en, "Atur pilihan default di halaman sistem Android.", "Adjust the default handler in Android settings."),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                    }
                }
                FilledTonalButton(
                    onClick = {
                        val pkg = ext.currentPackage
                        activeExt = null
                        AppManagerRepository.openSystemDefaultSettings(context, pkg)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(amL(en, "Buka setelan tautan sistem", "Open system link settings"))
                }
                TextButton(
                    onClick = { activeExt = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(amL(en, "Tutup", "Close"), color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 2. Aplikasi startup (Boot receivers + batasan latar)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
internal fun StartupSubpage(
    sessionCache: AppManagerSessionCache,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf(sessionCache.startupApps) }
    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var selectedPkg by remember { mutableStateOf<String?>(null) }

    fun loadStartup(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            val loaded = AppManagerRepository.loadStartupApps(
                context = context,
                forceRefresh = force,
                onProgress = { done, total -> scope.launch { scanProgress = done to total } }
            )
            entries = loaded
            sessionCache.startupApps = loaded
            scanProgress = null
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadStartup(force = false)
    }

    BackHandler(enabled = selectedPkg == null) {
        onBack()
    }

    val restrictedCount = remember(entries) {
        entries?.count { it.isPartiallyRestricted } ?: 0
    }

    val filtered = remember(entries, query, filter) {
        val list = entries.orEmpty()
        val q = query.trim().lowercase(Locale.ROOT)
        list.filter { entry ->
            val matchQ = q.isEmpty() ||
                entry.core.label.lowercase(Locale.ROOT).contains(q) ||
                entry.core.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "user" -> !entry.core.isSystem
                "sys" -> entry.core.isSystem
                "lim" -> entry.isPartiallyRestricted
                else -> true
            }
            matchQ && matchF
        }
    }

    PreloadAppIcons(filtered.map { it.core.packageName })

    val showColdSkeleton = rememberDelayedLoading(isLoading, entries == null)
    val selectedEntry = remember(entries, selectedPkg) {
        val pkg = selectedPkg ?: return@remember null
        entries?.firstOrNull { it.core.packageName == pkg }
    }

    fun updateEntry(pkg: String, transform: (StartupAppEntry) -> StartupAppEntry) {
        val updated = entries?.map { if (it.core.packageName == pkg) transform(it) else it }
        entries = updated
        sessionCache.startupApps = updated
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Aplikasi startup", "Startup apps"),
            subtitle = entries?.let {
                amL(en, "${it.size} aplikasi · $restrictedCount dibatasi", "${it.size} apps · $restrictedCount limited")
            } ?: amL(en, "Memindai pemicu saat menyala…", "Scanning boot triggers…"),
            onBack = onBack,
            backContentDescription = amL(en, "Kembali", "Back"),
            categoryIcon = Icons.Rounded.PowerSettingsNew,
            categoryAccent = cs.primary,
            actions = {
                AmRefreshIconButton(
                    isRefreshing = isLoading,
                    enabled = !isMutating,
                    contentDescription = amL(en, "Segarkan", "Refresh"),
                    onClick = { loadStartup(force = true) }
                )
            }
        )
        LynxIndeterminateStrip(visible = isLoading && entries != null)

        LynxPullToRefreshBox(
            isRefreshing = isLoading && entries != null,
            onRefresh = { loadStartup(force = true) },
            enabled = selectedEntry == null && !isMutating,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 32.dp)
            ) {
                item(key = "st_banner") {
                    AmBanner(
                        text = amL(
                            en,
                            "Hanya menonaktifkan pemicu boot atau membatasi latar — data & fungsi utama aplikasi tetap utuh.",
                            "Disables boot receivers or limits background only — app data and features stay intact."
                        ),
                        tone = AmTone.PRIMARY,
                        icon = Icons.Rounded.Shield
                    )
                    Spacer(Modifier.height(10.dp))
                }
                item(key = "st_search") {
                    AmSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = amL(en, "Cari aplikasi atau paket…", "Search app or package…"),
                        clearContentDescription = amL(en, "Bersihkan", "Clear")
                    )
                    Spacer(Modifier.height(9.dp))
                }
                item(key = "st_chips") {
                    AmChipStrip(
                        items = listOf(
                            "all" to amL(en, "Semua", "All"),
                            "user" to amL(en, "Pengguna", "User"),
                            "sys" to amL(en, "Sistem", "System"),
                            "lim" to amL(en, "Dibatasi", "Limited")
                        ),
                        selected = filter,
                        onSelect = { filter = it }
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (entries == null) {
                    if (showColdSkeleton) {
                        item(key = "st_skel") {
                            val prog = scanProgress
                            val title = if (prog != null && prog.second > 0) {
                                amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                            } else {
                                amL(en, "Memindai pemicu startup…", "Scanning startup receivers…")
                            }
                            val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                            AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                        }
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "st_empty") {
                        AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                    }
                } else {
                    itemsIndexed(
                        items = filtered,
                        key = { _, it -> it.core.packageName }
                    ) { idx, entry ->
                        val offCnt = entry.disabledReceiverCount
                        val (badgeTone, badgeText) = when {
                            entry.core.isCoreProtected -> AmTone.PRIMARY to amL(en, "Inti", "Core")
                            entry.isFullyRestricted -> AmTone.WARN to amL(en, "Dibatasi", "Limited")
                            entry.isPartiallyRestricted -> AmTone.WARN to amL(en, "Sebagian", "Partial")
                            else -> AmTone.OK to amL(en, "Aktif", "Active")
                        }
                        val sub = buildString {
                            append(if (entry.core.isSystem) amL(en, "Sistem", "System") else amL(en, "Pengguna", "User"))
                            append(" · ")
                            append(amL(en, "${entry.receivers.size} pemicu", "${entry.receivers.size} receivers"))
                            if (offCnt > 0) {
                                append(" · ")
                                append(amL(en, "$offCnt mati", "$offCnt off"))
                            }
                        }
                        AmGroupItemSurface(index = idx, lastIndex = filtered.lastIndex) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 58.dp)
                                    .clickable(role = Role.Button) { selectedPkg = entry.core.packageName }
                                    .padding(horizontal = 15.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AmAppAvatar(packageName = entry.core.packageName, size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.core.label,
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = sub,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.6.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                AmPill(text = badgeText, tone = badgeTone)
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Detail full-screen overlay (showBackArrow = true, no duplicate ×)
    selectedEntry?.let { entry ->
        val locked = entry.core.isCoreProtected || AppManagerRepository.isProtected(context, entry.core.packageName)
        LynxFullScreenOverlay(
            title = entry.core.label,
            subtitle = amL(en, "Kontrol startup & latar", "Startup & background control"),
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { selectedPkg = null },
            bottomBar = {
                if (locked) {
                    FilledTonalButton(
                        onClick = { selectedPkg = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(amL(en, "Tutup", "Close"), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (isMutating) return@FilledTonalButton
                                isMutating = true
                                scope.launch {
                                    val pkg = entry.core.packageName
                                    entry.receivers.filter { !it.isEnabled }.forEach { r ->
                                        AppManagerRepository.setReceiverEnabled(context, pkg, r.className, true)
                                    }
                                    AppManagerRepository.setAppOpMode(context, pkg, AppOpKey.BG_RUN, AppOpMode.ALLOW)
                                    updateEntry(pkg) { cur ->
                                        cur.copy(
                                            isBackgroundRestricted = false,
                                            receivers = cur.receivers.map { it.copy(isEnabled = true) }
                                        )
                                    }
                                    isMutating = false
                                    Toast.makeText(
                                        context,
                                        amL(en, "Semua pemicu diaktifkan kembali", "All receivers re-enabled"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = !isMutating,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(amL(en, "Aktifkan semua", "Enable all"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = { selectedPkg = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(amL(en, "Selesai", "Done"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        ) {
            LynxIndeterminateStrip(visible = isMutating)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmAppSummaryCard(
                    pkg = entry.core.packageName,
                    label = entry.core.label,
                    isProtected = locked,
                    en = en
                )
                if (locked) {
                    AmBanner(
                        text = amL(
                            en,
                            "Komponen inti sistem & Lynx dikunci otomatis agar perangkat, alarm, dan otomasi tidak terganggu.",
                            "Core system & Lynx components are locked so calls, alarms, and automation stay safe."
                        ),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                }

                // Background run restriction switch
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = amL(en, "Batasi jalan di latar", "Restrict background run"),
                                color = cs.onSurface,
                                fontSize = 13.8.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = amL(
                                    en,
                                    "Disarankan di Android 11+ agar aplikasi tidak aktif sendiri di latar belakang",
                                    "Recommended on Android 11+ to limit automatic background activity"
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.4.sp,
                                lineHeight = 15.5.sp
                            )
                        }
                        Switch(
                            checked = entry.isBackgroundRestricted,
                            enabled = !locked && !isMutating,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isMutating = true
                                scope.launch {
                                    val res = AppManagerRepository.setAppOpMode(
                                        context,
                                        entry.core.packageName,
                                        AppOpKey.BG_RUN,
                                        if (checked) AppOpMode.IGNORE else AppOpMode.ALLOW
                                    )
                                    isMutating = false
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                    if (res.ok) {
                                        updateEntry(entry.core.packageName) { it.copy(isBackgroundRestricted = checked) }
                                    }
                                }
                            }
                        )
                    }
                }

                SettingsGroupLabel(
                    text = amL(en, "Pemicu saat menyala (${entry.receivers.size})", "Boot receivers (${entry.receivers.size})"),
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 0.dp)
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        entry.receivers.forEachIndexed { rIdx, r ->
                            if (rIdx > 0) SettingsInsetDivider(fullWidth = false, startPadding = 14.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = r.action,
                                        color = cs.onSurface,
                                        fontSize = 11.8.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = r.className,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 10.6.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = r.isEnabled,
                                    enabled = !locked && !isMutating,
                                    onCheckedChange = { checked ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        isMutating = true
                                        scope.launch {
                                            val res = AppManagerRepository.setReceiverEnabled(
                                                context,
                                                entry.core.packageName,
                                                r.className,
                                                checked
                                            )
                                            isMutating = false
                                            Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                            if (res.ok) {
                                                updateEntry(entry.core.packageName) { cur ->
                                                    cur.copy(
                                                        receivers = cur.receivers.map { item ->
                                                            if (item.className == r.className && item.action == r.action) {
                                                                item.copy(isEnabled = checked)
                                                            } else item
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 3. Izin lanjutan (App Ops per aplikasi)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
internal fun PermissionsSubpage(
    sessionCache: AppManagerSessionCache,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf(sessionCache.appOpsEntries) }
    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var selectedPkg by remember { mutableStateOf<String?>(null) }

    fun loadOps(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            val loaded = AppManagerRepository.loadAppOpsSummary(
                context = context,
                forceRefresh = force,
                onProgress = { done, total -> scope.launch { scanProgress = done to total } }
            )
            entries = loaded
            sessionCache.appOpsEntries = loaded
            scanProgress = null
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadOps(force = false)
    }

    BackHandler(enabled = selectedPkg == null) {
        onBack()
    }

    val filtered = remember(entries, query, filter) {
        val list = entries.orEmpty()
        val q = query.trim().lowercase(Locale.ROOT)
        val opKeyFilter = AppOpKey.values().firstOrNull { it.key == filter }
        list.filter { entry ->
            val matchQ = q.isEmpty() ||
                entry.core.label.lowercase(Locale.ROOT).contains(q) ||
                entry.core.packageName.lowercase(Locale.ROOT).contains(q)
            if (!matchQ) return@filter false
            when {
                filter == "all" -> true
                filter == "lim" -> entry.deniedCount > 0
                opKeyFilter != null -> {
                    val m = entry.ops[opKeyFilter] ?: AppOpMode.ALLOW
                    m == AppOpMode.ALLOW || m == AppOpMode.FOREGROUND
                }
                else -> true
            }
        }
    }

    PreloadAppIcons(filtered.map { it.core.packageName })

    val restrictedApps = remember(entries) {
        entries?.count { !it.core.isCoreProtected && it.deniedCount > 0 } ?: 0
    }
    val showColdSkeleton = rememberDelayedLoading(isLoading, entries == null)

    val selectedEntry = remember(entries, selectedPkg) {
        val pkg = selectedPkg ?: return@remember null
        entries?.firstOrNull { it.core.packageName == pkg }
    }

    fun updateOps(pkg: String, nextOps: Map<AppOpKey, AppOpMode>) {
        val updated = entries?.map { if (it.core.packageName == pkg) it.copy(ops = nextOps) else it }
        entries = updated
        sessionCache.appOpsEntries = updated
    }

    // Refresh exact per-package ops when opening detail overlay
    LaunchedEffect(selectedPkg) {
        val pkg = selectedPkg ?: return@LaunchedEffect
        isLoadingDetail = true
        val exact = AppManagerRepository.loadAppOpsForPackage(context, pkg)
        if (exact.isNotEmpty()) {
            updateOps(pkg, exact)
        }
        isLoadingDetail = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Izin lanjutan", "Advanced permissions"),
            subtitle = entries?.let {
                amL(en, "${it.size} aplikasi · $restrictedApps dibatasi", "${it.size} apps · $restrictedApps limited")
            } ?: amL(en, "Kontrol izin lanjutan per aplikasi", "Per-app advanced permissions"),
            onBack = onBack,
            backContentDescription = amL(en, "Kembali", "Back"),
            categoryIcon = Icons.Rounded.Shield,
            categoryAccent = cs.primary,
            actions = {
                AmRefreshIconButton(
                    isRefreshing = isLoading,
                    enabled = !isMutating,
                    contentDescription = amL(en, "Segarkan", "Refresh"),
                    onClick = { loadOps(force = true) }
                )
            }
        )
        LynxIndeterminateStrip(visible = isLoading && entries != null)

        LynxPullToRefreshBox(
            isRefreshing = isLoading && entries != null,
            onRefresh = { loadOps(force = true) },
            enabled = selectedEntry == null && !isMutating,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 32.dp)
            ) {
                item(key = "pm_search") {
                    AmSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = amL(en, "Cari aplikasi…", "Search app…"),
                        clearContentDescription = amL(en, "Bersihkan", "Clear")
                    )
                    Spacer(Modifier.height(9.dp))
                }
                item(key = "pm_chips") {
                    AmChipStrip(
                        items = listOf(
                            "all" to amL(en, "Semua", "All"),
                            "lim" to amL(en, "Dibatasi", "Limited"),
                            "bg_loc" to amL(en, "Lokasi", "Location"),
                            "cam_mic" to amL(en, "Kamera/Mic", "Cam/Mic"),
                            "clipboard" to "Clipboard",
                            "overlay" to "Overlay",
                            "bg_run" to amL(en, "Latar", "Background")
                        ),
                        selected = filter,
                        onSelect = { filter = it }
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (entries == null) {
                    if (showColdSkeleton) {
                        item(key = "pm_skel") {
                            val prog = scanProgress
                            val title = if (prog != null && prog.second > 0) {
                                amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                            } else {
                                amL(en, "Memindai status izin…", "Scanning permissions…")
                            }
                            val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                            AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                        }
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "pm_empty") {
                        AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                    }
                } else {
                    itemsIndexed(
                        items = filtered,
                        key = { _, it -> it.core.packageName }
                    ) { idx, entry ->
                        val denyCnt = entry.deniedCount
                        val isCore = entry.core.isCoreProtected
                        AmGroupItemSurface(index = idx, lastIndex = filtered.lastIndex) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 58.dp)
                                    .clickable(role = Role.Button) { selectedPkg = entry.core.packageName }
                                    .padding(horizontal = 15.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AmAppAvatar(packageName = entry.core.packageName, size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = entry.core.label,
                                            color = cs.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isCore) {
                                            AmPill(text = amL(en, "Inti", "Core"), tone = AmTone.PRIMARY)
                                        }
                                    }
                                    Text(
                                        text = entry.core.packageName,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 10.6.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = if (denyCnt > 0) amL(en, "$denyCnt tolak", "$denyCnt denied") else amL(en, "Penuh", "Full"),
                                    color = if (denyCnt > 0 && !isCore) sem.warn else cs.onSurfaceVariant,
                                    fontSize = 11.6.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedEntry?.let { entry ->
        val locked = entry.core.isCoreProtected || AppManagerRepository.isProtected(context, entry.core.packageName)
        LynxFullScreenOverlay(
            title = entry.core.label,
            subtitle = amL(en, "Izin lanjutan aplikasi", "Advanced app permissions"),
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { selectedPkg = null },
            bottomBar = {
                if (locked) {
                    FilledTonalButton(
                        onClick = { selectedPkg = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(amL(en, "Tutup", "Close"), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (isMutating) return@FilledTonalButton
                                isMutating = true
                                scope.launch {
                                    val res = AppManagerRepository.resetAppOps(context, entry.core.packageName)
                                    if (res.ok) {
                                        val refreshed = AppManagerRepository.loadAppOpsForPackage(context, entry.core.packageName)
                                        if (refreshed.isNotEmpty()) updateOps(entry.core.packageName, refreshed)
                                    }
                                    isMutating = false
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = !isMutating,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(amL(en, "Reset bawaan", "Reset default"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = { selectedPkg = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(amL(en, "Selesai", "Done"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        ) {
            LynxIndeterminateStrip(visible = isLoadingDetail || isMutating)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmAppSummaryCard(
                    pkg = entry.core.packageName,
                    label = entry.core.label,
                    isProtected = locked,
                    en = en,
                    iconSize = 38.dp
                )
                if (locked) {
                    AmBanner(
                        text = amL(
                            en,
                            "Izin paket inti sistem & Lynx dikunci otomatis agar layanan utama tetap aman.",
                            "Core system & Lynx permissions are locked to keep essential services safe."
                        ),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val keys = AppOpKey.values()
                        keys.forEachIndexed { idx, opKey ->
                            if (idx > 0) SettingsInsetDivider(fullWidth = true)
                            val curMode = entry.ops[opKey] ?: AppOpMode.ALLOW
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (en) opKey.labelEn else opKey.labelId,
                                    color = cs.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    AppOpMode.values().forEach { mode ->
                                        val isSel = mode == curMode
                                        val (selBg, selBorder, selFg) = when (mode) {
                                            AppOpMode.ALLOW -> Triple(
                                                sem.safe.copy(alpha = 0.16f),
                                                sem.safe,
                                                sem.safe
                                            )
                                            AppOpMode.FOREGROUND -> Triple(
                                                cs.primaryContainer.copy(alpha = 0.78f),
                                                cs.primary,
                                                cs.onPrimaryContainer
                                            )
                                            AppOpMode.IGNORE -> Triple(
                                                sem.warnContainer.copy(alpha = 0.65f),
                                                sem.warn,
                                                sem.warn
                                            )
                                        }
                                        val bg = if (isSel) selBg else settingsControlTrackColor()
                                        val border = if (isSel) selBorder else cs.outlineVariant.copy(alpha = 0.4f)
                                        val fg = if (isSel) selFg else cs.onSurfaceVariant

                                        Surface(
                                            onClick = {
                                                if (locked || isMutating || mode == curMode) return@Surface
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                isMutating = true
                                                scope.launch {
                                                    val res = AppManagerRepository.setAppOpMode(context, entry.core.packageName, opKey, mode)
                                                    isMutating = false
                                                    if (res.ok) {
                                                        updateOps(entry.core.packageName, entry.ops + (opKey to mode))
                                                    } else {
                                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            enabled = !locked && !isMutating,
                                            shape = RoundedCornerShape(10.dp),
                                            color = bg,
                                            border = BorderStroke(0.9.dp, border),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 42.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 4.dp)
                                            ) {
                                                Text(
                                                    text = if (en) mode.labelEn else mode.labelId,
                                                    color = if (locked) fg.copy(alpha = 0.55f) else fg,
                                                    fontSize = 11.2.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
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
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 4. Aktivitas latar (Standby Buckets & Doze)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
internal fun BackgroundSubpage(
    sessionCache: AppManagerSessionCache,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf(sessionCache.backgroundEntries) }
    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var selectedPkg by remember { mutableStateOf<String?>(null) }

    fun loadBg(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            val loaded = AppManagerRepository.loadBackgroundEntries(
                context = context,
                forceRefresh = force,
                onProgress = { done, total -> scope.launch { scanProgress = done to total } }
            )
            entries = loaded
            sessionCache.backgroundEntries = loaded
            scanProgress = null
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadBg(force = false)
    }

    BackHandler(enabled = selectedPkg == null) {
        onBack()
    }

    val activeWorkCnt = remember(entries) {
        entries?.count { it.bucket == StandbyBucket.ACTIVE || it.bucket == StandbyBucket.WORKING } ?: 0
    }
    val rareStrictCnt = remember(entries) {
        entries?.count { it.bucket == StandbyBucket.RARE || it.bucket == StandbyBucket.RESTRICTED } ?: 0
    }
    val dozeExemptCnt = remember(entries) {
        entries?.count { it.isDozeExempt } ?: 0
    }

    val filtered = remember(entries, query, filter) {
        val list = entries.orEmpty()
        val q = query.trim().lowercase(Locale.ROOT)
        list.filter { entry ->
            val matchQ = q.isEmpty() ||
                entry.core.label.lowercase(Locale.ROOT).contains(q) ||
                entry.core.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "all" -> true
                else -> entry.bucket.cmdValue == filter
            }
            matchQ && matchF
        }
    }

    PreloadAppIcons(filtered.map { it.core.packageName })

    val showColdSkeleton = rememberDelayedLoading(isLoading, entries == null)
    val selectedEntry = remember(entries, selectedPkg) {
        val pkg = selectedPkg ?: return@remember null
        entries?.firstOrNull { it.core.packageName == pkg }
    }

    fun updateEntry(pkg: String, transform: (BackgroundAppEntry) -> BackgroundAppEntry) {
        val updated = entries?.map { if (it.core.packageName == pkg) transform(it) else it }
        entries = updated
        sessionCache.backgroundEntries = updated
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Aktivitas latar", "Background activity"),
            subtitle = amL(en, "Bucket siaga & pengecualian Doze", "Standby buckets & Doze exemptions"),
            onBack = onBack,
            backContentDescription = amL(en, "Kembali", "Back"),
            categoryIcon = Icons.Rounded.DarkMode,
            categoryAccent = cs.primary,
            actions = {
                AmRefreshIconButton(
                    isRefreshing = isLoading,
                    enabled = !isMutating,
                    contentDescription = amL(en, "Segarkan", "Refresh"),
                    onClick = { loadBg(force = true) }
                )
            }
        )
        LynxIndeterminateStrip(visible = isLoading && entries != null)

        LynxPullToRefreshBox(
            isRefreshing = isLoading && entries != null,
            onRefresh = { loadBg(force = true) },
            enabled = selectedEntry == null && !isMutating,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 32.dp)
            ) {
                item(key = "bg_metrics") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AmMetricTile(
                            label = amL(en, "Aktif / Harian", "Active / Work"),
                            value = if (entries != null) activeWorkCnt.toString() else "—",
                            valueColor = sem.safe,
                            modifier = Modifier.weight(1f)
                        )
                        AmMetricTile(
                            label = amL(en, "Jarang / Ketat", "Rare / Strict"),
                            value = if (entries != null) rareStrictCnt.toString() else "—",
                            valueColor = sem.warn,
                            modifier = Modifier.weight(1f)
                        )
                        AmMetricTile(
                            label = amL(en, "Bebas Doze", "Doze exempt"),
                            value = if (entries != null) dozeExemptCnt.toString() else "—",
                            valueColor = cs.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                item(key = "bg_search") {
                    AmSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = amL(en, "Cari aplikasi…", "Search app…"),
                        clearContentDescription = amL(en, "Bersihkan", "Clear")
                    )
                    Spacer(Modifier.height(9.dp))
                }
                item(key = "bg_chips") {
                    AmChipStrip(
                        items = listOf(
                            "all" to amL(en, "Semua", "All"),
                            StandbyBucket.ACTIVE.cmdValue to amL(en, "Aktif", "Active"),
                            StandbyBucket.WORKING.cmdValue to amL(en, "Harian", "Working"),
                            StandbyBucket.FREQUENT.cmdValue to amL(en, "Sering", "Frequent"),
                            StandbyBucket.RARE.cmdValue to amL(en, "Jarang", "Rare"),
                            StandbyBucket.RESTRICTED.cmdValue to amL(en, "Dibatasi", "Restricted")
                        ),
                        selected = filter,
                        onSelect = { filter = it }
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (entries == null) {
                    if (showColdSkeleton) {
                        item(key = "bg_skel") {
                            val prog = scanProgress
                            val title = if (prog != null && prog.second > 0) {
                                amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                            } else {
                                amL(en, "Membaca bucket siaga…", "Reading standby buckets…")
                            }
                            val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                            AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                        }
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "bg_empty") {
                        AmEmptyBox(amL(en, "Tidak ada aplikasi pada kategori ini.", "No apps in this bucket."))
                    }
                } else {
                    itemsIndexed(
                        items = filtered,
                        key = { _, it -> it.core.packageName }
                    ) { idx, entry ->
                        val pillTone = when (entry.bucket) {
                            StandbyBucket.RESTRICTED, StandbyBucket.RARE -> AmTone.WARN
                            StandbyBucket.ACTIVE -> AmTone.OK
                            else -> AmTone.NEUTRAL
                        }
                        val sub = buildString {
                            append(if (entry.isDozeExempt) amL(en, "Bebas Doze", "Doze exempt") else amL(en, "Ikut Doze", "Follows Doze"))
                            if (entry.core.isCoreProtected) {
                                append(" · ")
                                append(amL(en, "Inti", "Core"))
                            }
                        }
                        AmGroupItemSurface(index = idx, lastIndex = filtered.lastIndex) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 58.dp)
                                    .clickable(role = Role.Button) { selectedPkg = entry.core.packageName }
                                    .padding(horizontal = 15.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AmAppAvatar(packageName = entry.core.packageName, size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.core.label,
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = sub,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.6.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                AmPill(text = if (en) entry.bucket.labelEn else entry.bucket.labelId, tone = pillTone)
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedEntry?.let { entry ->
        val locked = entry.core.isCoreProtected || AppManagerRepository.isProtected(context, entry.core.packageName)
        LynxModalBottomSheet(
            title = entry.core.label,
            subtitle = amL(en, "Atur bucket siaga & Doze", "Set standby bucket & Doze"),
            onDismiss = { selectedPkg = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (locked) {
                    AmBanner(
                        text = amL(
                            en,
                            "Bucket paket inti sistem & Lynx dilindungi agar notifikasi penting tetap tepat waktu.",
                            "Core system & Lynx buckets are locked so critical services stay responsive."
                        ),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        StandbyBucket.values().forEach { bucket ->
                            AmRadioRow(
                                title = if (en) bucket.labelEn else bucket.labelId,
                                subtitle = null,
                                selected = entry.bucket == bucket,
                                enabled = !locked && !isMutating,
                                onClick = {
                                    if (bucket == entry.bucket) return@AmRadioRow
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isMutating = true
                                    scope.launch {
                                        val res = AppManagerRepository.setStandbyBucket(context, entry.core.packageName, bucket)
                                        isMutating = false
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                        if (res.ok) {
                                            updateEntry(entry.core.packageName) { it.copy(bucket = bucket) }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 58.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = amL(en, "Kecualikan dari Doze", "Exempt from Doze"),
                                color = cs.onSurface,
                                fontSize = 13.8.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = amL(en, "Notifikasi tepat waktu saat layar mati", "Timely alerts during deep sleep"),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.4.sp
                            )
                        }
                        Switch(
                            checked = entry.isDozeExempt,
                            enabled = !locked && !isMutating,
                            onCheckedChange = { checked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isMutating = true
                                scope.launch {
                                    val res = AppManagerRepository.setDozeExempt(context, entry.core.packageName, checked)
                                    isMutating = false
                                    Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                    if (res.ok) {
                                        updateEntry(entry.core.packageName) { it.copy(isDozeExempt = checked) }
                                    }
                                }
                            }
                        )
                    }
                }
                TextButton(
                    onClick = { selectedPkg = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(amL(en, "Tutup", "Close"), color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AmMetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = settingsControlTrackColor(),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.4.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                color = valueColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 5. Bekukan & debloat (+ Daftar bekukan JSON import/export)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
internal fun FreezeSubpage(
    catalogApps: List<CoreAppInfo>,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var selectedPkg by remember { mutableStateOf<String?>(null) }
    var showFreezeList by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<FreezeListPayload?>(null) }

    fun loadCatalog(force: Boolean) {
        if (isLoading) return
        isLoading = true
        scanProgress = null
        scope.launch {
            LynxAppCatalog.getApps(
                context = context,
                forceRefresh = force,
                onProgress = { done, total -> scope.launch { scanProgress = done to total } }
            )
            scanProgress = null
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadCatalog(force = false)
    }

    BackHandler(enabled = selectedPkg == null && !showFreezeList && pendingImport == null) {
        onBack()
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        val buf = ByteArray(512_001)
                        val read = inp.read(buf)
                        if (read > 0) String(buf, 0, read.coerceAtMost(512_000), Charsets.UTF_8) else ""
                    }.orEmpty()
                }.getOrDefault("")
            }
            val parsed = AppManagerRepository.parseFreezeListJson(raw)
            parsed.onSuccess { payload ->
                if (payload.packages.isEmpty()) {
                    Toast.makeText(context, amL(en, "Daftar tidak berisi paket yang valid.", "List contains no valid packages."), Toast.LENGTH_SHORT).show()
                } else {
                    pendingImport = payload
                }
            }.onFailure {
                Toast.makeText(context, amL(en, "Format berkas JSON tidak dikenali.", "Unrecognized JSON list format."), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val frozenCount = remember(catalogApps) {
        catalogApps.count { !it.isCoreProtected && (!it.isEnabled || it.isSuspended) }
    }

    val filtered = remember(catalogApps, query, filter) {
        val q = query.trim().lowercase(Locale.ROOT)
        catalogApps.filter { app ->
            val matchQ = q.isEmpty() ||
                app.label.lowercase(Locale.ROOT).contains(q) ||
                app.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "user" -> !app.isSystem
                "sys" -> app.isSystem
                "frz" -> !app.isEnabled || app.isSuspended
                else -> true
            }
            matchQ && matchF
        }
    }

    PreloadAppIcons(filtered.map { it.packageName })

    val showColdSkeleton = rememberDelayedLoading(isLoading, catalogApps.isEmpty())
    val selectedApp = remember(catalogApps, selectedPkg) {
        val pkg = selectedPkg ?: return@remember null
        catalogApps.firstOrNull { it.packageName == pkg }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Bekukan & debloat", "Freeze & debloat"),
            subtitle = amL(en, "$frozenCount dibekukan · data tetap aman", "$frozenCount frozen · data kept safe"),
            onBack = onBack,
            backContentDescription = amL(en, "Kembali", "Back"),
            categoryIcon = Icons.Rounded.AcUnit,
            categoryAccent = cs.primary,
            actions = {
                IconButton(
                    onClick = { showFreezeList = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = amL(en, "Daftar bekukan", "Freeze list"),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        )
        LynxIndeterminateStrip(visible = (isLoading && catalogApps.isNotEmpty()) || isMutating)

        LynxPullToRefreshBox(
            isRefreshing = isLoading && catalogApps.isNotEmpty(),
            onRefresh = { loadCatalog(force = true) },
            enabled = selectedApp == null && !showFreezeList && !isMutating,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 32.dp)
            ) {
                item(key = "fr_banner") {
                    AmBanner(
                        text = amL(
                            en,
                            "Membekukan aplikasi tidak menghapus data dan dapat dikembalikan kapan saja. Simpan daftar agar mudah dipulihkan setelah update ROM.",
                            "Freezing keeps app data intact and is fully reversible. Export the list to restore after ROM updates."
                        ),
                        tone = AmTone.NEUTRAL,
                        icon = Icons.Rounded.Info
                    )
                    Spacer(Modifier.height(10.dp))
                }
                item(key = "fr_search") {
                    AmSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = amL(en, "Cari aplikasi…", "Search app…"),
                        clearContentDescription = amL(en, "Bersihkan", "Clear")
                    )
                    Spacer(Modifier.height(9.dp))
                }
                item(key = "fr_chips") {
                    AmChipStrip(
                        items = listOf(
                            "all" to amL(en, "Semua", "All"),
                            "user" to amL(en, "Pengguna", "User"),
                            "sys" to amL(en, "Sistem", "System"),
                            "frz" to amL(en, "Dibekukan", "Frozen")
                        ),
                        selected = filter,
                        onSelect = { filter = it }
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (catalogApps.isEmpty()) {
                    if (showColdSkeleton) {
                        item(key = "fr_skel") {
                            val prog = scanProgress
                            val title = if (prog != null && prog.second > 0) {
                                amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                            } else {
                                amL(en, "Memuat katalog aplikasi…", "Loading app catalog…")
                            }
                            val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                            AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                        }
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "fr_empty") {
                        AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                    }
                } else {
                    itemsIndexed(
                        items = filtered,
                        key = { _, it -> it.packageName }
                    ) { idx, app ->
                        val (pillTone, pillText) = when {
                            app.isCoreProtected -> AmTone.PRIMARY to amL(en, "Inti", "Core")
                            !app.isEnabled -> AmTone.WARN to amL(en, "Dibekukan", "Frozen")
                            app.isSuspended -> AmTone.WARN to amL(en, "Ditangguhkan", "Suspended")
                            else -> AmTone.OK to amL(en, "Aktif", "Active")
                        }
                        val sub = "${if (app.isSystem) amL(en, "Sistem", "System") else amL(en, "Pengguna", "User")} · ${formatApkSize(app.apkSizeBytes)}"
                        AmGroupItemSurface(index = idx, lastIndex = filtered.lastIndex) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 58.dp)
                                    .clickable(role = Role.Button) { selectedPkg = app.packageName }
                                    .padding(horizontal = 15.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AmAppAvatar(packageName = app.packageName, size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        color = cs.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = sub,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.6.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                AmPill(text = pillText, tone = pillTone)
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Freeze / Suspend / Restore action sheet
    selectedApp?.let { app ->
        val locked = app.isCoreProtected || AppManagerRepository.isProtected(context, app.packageName)
        LynxModalBottomSheet(
            title = app.label,
            subtitle = if (locked) app.packageName else if (app.isSystem) amL(en, "Aplikasi sistem", "System app") else amL(en, "Aplikasi pengguna", "User app"),
            onDismiss = { selectedPkg = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (locked) {
                    AmBanner(
                        text = amL(
                            en,
                            "Paket inti sistem & Lynx dilindungi agar perangkat tidak gagal boot atau kehilangan layanan utama.",
                            "Core system packages and Lynx are locked to prevent boot or service issues."
                        ),
                        tone = AmTone.WARN,
                        icon = Icons.Rounded.Lock
                    )
                    FilledTonalButton(
                        onClick = { selectedPkg = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(amL(en, "Tutup", "Close"))
                    }
                } else {
                    AmAppSummaryCard(
                        pkg = app.packageName,
                        label = app.label,
                        isProtected = false,
                        en = en,
                        iconSize = 38.dp
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = settingsSheetCardColor(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = amL(
                                en,
                                "Membekukan menyembunyikan aplikasi dan menghentikannya sepenuhnya. Menangguhkan membiarkan ikon tetap terlihat namun dijeda sementara.",
                                "Freezing hides and stops the app completely. Suspending keeps the icon visible while pausing use."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                    val isActive = app.isEnabled && !app.isSuspended
                    if (isActive) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isMutating = true
                                    scope.launch {
                                        val res = AppManagerRepository.suspendApp(context, app.packageName)
                                        isMutating = false
                                        selectedPkg = null
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                enabled = !isMutating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(amL(en, "Tangguhkan", "Suspend"), maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isMutating = true
                                    scope.launch {
                                        val res = AppManagerRepository.freezeApp(context, app.packageName)
                                        isMutating = false
                                        selectedPkg = null
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                enabled = !isMutating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(amL(en, "Bekukan", "Freeze"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                onClick = { selectedPkg = null },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(amL(en, "Batal", "Cancel"), color = cs.onSurfaceVariant)
                            }
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isMutating = true
                                    scope.launch {
                                        val res = AppManagerRepository.restoreApp(context, app.packageName)
                                        isMutating = false
                                        selectedPkg = null
                                        Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                enabled = !isMutating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(amL(en, "Aktifkan kembali", "Restore app"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    // Freeze list JSON snapshot / import / export overlay
    if (showFreezeList) {
        val frozenItems = remember(catalogApps) {
            catalogApps
                .filter { !it.isCoreProtected && (!it.isEnabled || it.isSuspended) }
                .map { FreezeListItem(it.packageName, if (!it.isEnabled) "disable-user" else "suspend") }
        }
        val jsonSnapshot = remember(frozenItems) {
            AppManagerRepository.buildFreezeListJson(frozenItems)
        }
        LynxFullScreenOverlay(
            title = amL(en, "Daftar bekukan", "Freeze list"),
            subtitle = amL(en, "Cadangkan & pulihkan", "Back up & restore"),
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { showFreezeList = false },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                        enabled = !isMutating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Impor daftar", "Import"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            if (isMutating) return@Button
                            isMutating = true
                            scope.launch {
                                val res = AppManagerRepository.exportFreezeListToDownloads(context, catalogApps)
                                isMutating = false
                                Toast.makeText(context, if (en) res.messageEn else res.messageId, Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !isMutating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(amL(en, "Ekspor JSON", "Export JSON"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        ) {
            LynxIndeterminateStrip(visible = isMutating)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = amL(en, "Snapshot saat ini (${frozenItems.size})", "Current snapshot (${frozenItems.size})"),
                            color = cs.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        SelectionContainer {
                            Text(
                                text = jsonSnapshot,
                                color = cs.onSurfaceVariant,
                                fontSize = 10.8.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
                Text(
                    text = amL(
                        en,
                        "Simpan ke Download/Lynx/ agar mudah dipulihkan setelah pindah atau memperbarui ROM.",
                        "Save to Download/Lynx/ for easy restore after switching or updating ROMs."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }

    // Confirm dialog before applying imported freeze list
    pendingImport?.let { payload ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            containerColor = settingsSheetCardColor(),
            title = {
                Text(
                    text = amL(en, "Terapkan daftar bekukan?", "Apply freeze list?"),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = amL(
                        en,
                        "Sebanyak ${payload.count} paket akan dibekukan atau ditangguhkan sesuai berkas JSON. Paket inti sistem dan Lynx akan dilewati otomatis.",
                        "${payload.count} packages will be frozen or suspended according to the JSON file. Core system packages and Lynx are skipped automatically."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingImport = null
                        isMutating = true
                        scope.launch {
                            val (okCnt, skipCnt) = AppManagerRepository.applyFreezeList(context, payload)
                            isMutating = false
                            Toast.makeText(
                                context,
                                amL(en, "$okCnt diterapkan · $skipCnt dilewati", "$okCnt applied · $skipCnt skipped"),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(amL(en, "Terapkan", "Apply"), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingImport = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(amL(en, "Batal", "Cancel"), color = cs.onSurfaceVariant)
                }
            }
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 6. Cadangan APK (Single & Split .apks batch export)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
internal fun ApkBackupSubpage(
    catalogApps: List<CoreAppInfo>,
    en: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf<ApkExportProgress?>(null) }
    var scanProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("user") }
    var selectedPkgs by remember { mutableStateOf(setOf<String>()) }
    var detailPkg by remember { mutableStateOf<String?>(null) }

    fun loadCatalog(force: Boolean) {
        if (isLoading || isExporting) return
        isLoading = true
        scanProgress = null
        scope.launch {
            LynxAppCatalog.getApps(
                context = context,
                forceRefresh = force,
                onProgress = { done, total -> scope.launch { scanProgress = done to total } }
            )
            scanProgress = null
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadCatalog(force = false)
    }

    BackHandler(enabled = detailPkg == null && !isExporting) {
        onBack()
    }

    val filtered = remember(catalogApps, query, filter) {
        val q = query.trim().lowercase(Locale.ROOT)
        catalogApps.filter { app ->
            val matchQ = q.isEmpty() ||
                app.label.lowercase(Locale.ROOT).contains(q) ||
                app.packageName.lowercase(Locale.ROOT).contains(q)
            val matchF = when (filter) {
                "user" -> !app.isSystem
                "sys" -> app.isSystem
                else -> true
            }
            matchQ && matchF
        }
    }

    val selectedApps = remember(catalogApps, selectedPkgs) {
        catalogApps.filter { it.packageName in selectedPkgs }
    }
    val totalSelectedBytes = remember(selectedApps) {
        selectedApps.sumOf { it.apkSizeBytes }
    }

    PreloadAppIcons(filtered.map { it.packageName })

    val showColdSkeleton = rememberDelayedLoading(isLoading, catalogApps.isEmpty())
    val detailApp = remember(catalogApps, detailPkg) {
        val pkg = detailPkg ?: return@remember null
        catalogApps.firstOrNull { it.packageName == pkg }
    }

    fun startExport(targets: List<CoreAppInfo>, clearSelectionOnDone: Boolean) {
        if (isExporting || targets.isEmpty()) return
        isExporting = true
        exportProgress = ApkExportProgress(0, targets.size, targets.first().label, 0f)
        scope.launch {
            val res = AppManagerRepository.exportApkBundles(context, targets) { prog ->
                scope.launch { exportProgress = prog }
            }
            isExporting = false
            exportProgress = null
            if (clearSelectionOnDone && res.failedCount == 0) {
                selectedPkgs = emptySet()
            }
            val msg = if (res.failedCount > 0) {
                amL(
                    en,
                    "${res.exportedCount} disimpan, ${res.failedCount} gagal (${res.displayLocation})",
                    "${res.exportedCount} saved, ${res.failedCount} failed (${res.displayLocation})"
                )
            } else {
                amL(
                    en,
                    "${res.exportedCount} paket disimpan ke ${res.displayLocation}",
                    "${res.exportedCount} packages saved to ${res.displayLocation}"
                )
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Cadangan APK", "APK backup"),
            subtitle = amL(en, "Simpan APK tunggal atau split bundle", "Export single APK or split bundles"),
            onBack = { if (!isExporting) onBack() },
            backContentDescription = amL(en, "Kembali", "Back"),
            categoryIcon = Icons.Rounded.Inventory2,
            categoryAccent = cs.primary,
            actions = {
                AmRefreshIconButton(
                    isRefreshing = isLoading,
                    enabled = !isExporting,
                    contentDescription = amL(en, "Segarkan", "Refresh"),
                    onClick = { loadCatalog(force = true) }
                )
            }
        )
        LynxIndeterminateStrip(visible = isLoading && catalogApps.isNotEmpty() && !isExporting)

        // Smooth live batch export progress bar
        AnimatedVisibility(
            visible = isExporting && exportProgress != null,
            enter = fadeIn(tween(180)) + expandVertically(tween(200)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
        ) {
            exportProgress?.let { p ->
                val curIdx = (p.doneCount + 1).coerceAtMost(p.totalCount.coerceAtLeast(1))
                val label = if (p.currentAppLabel.isNotBlank()) {
                    amL(
                        en,
                        "Menyimpan $curIdx/${p.totalCount} · ${p.currentAppLabel}…",
                        "Saving $curIdx/${p.totalCount} · ${p.currentAppLabel}…"
                    )
                } else {
                    amL(en, "Menyelesaikan ekspor…", "Finalizing export…")
                }
                Surface(
                    color = if (isDark) cs.surfaceContainerLow else cs.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LynxLivePulseDot(color = cs.primary, size = 7.dp)
                            Text(
                                text = label,
                                color = cs.onSurface,
                                fontSize = 12.2.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(p.fraction.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                                color = cs.primary,
                                fontSize = 11.6.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        LynxSmoothProgressBar(progress = p.fraction, height = 5.dp)
                    }
                }
            }
        }

        LynxPullToRefreshBox(
            isRefreshing = isLoading && catalogApps.isNotEmpty(),
            onRefresh = { loadCatalog(force = true) },
            enabled = detailApp == null && !isExporting,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp)
            ) {
                item(key = "apk_search") {
                    AmSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = amL(en, "Cari aplikasi…", "Search app…"),
                        clearContentDescription = amL(en, "Bersihkan", "Clear")
                    )
                    Spacer(Modifier.height(9.dp))
                }
                item(key = "apk_chips") {
                    AmChipStrip(
                        items = listOf(
                            "user" to amL(en, "Pengguna", "User"),
                            "sys" to amL(en, "Sistem", "System"),
                            "all" to amL(en, "Semua", "All")
                        ),
                        selected = filter,
                        onSelect = { filter = it }
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (catalogApps.isEmpty()) {
                    if (showColdSkeleton) {
                        item(key = "apk_skel") {
                            val prog = scanProgress
                            val title = if (prog != null && prog.second > 0) {
                                amL(en, "Memindai ${prog.first}/${prog.second} aplikasi…", "Scanning ${prog.first}/${prog.second} apps…")
                            } else {
                                amL(en, "Memuat katalog paket…", "Loading package list…")
                            }
                            val frac = if (prog != null && prog.second > 0) prog.first.toFloat() / prog.second else null
                            AmLoadingPlaceholder(title = title, progress = frac, rowCount = 7)
                        }
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "apk_empty") {
                        AmEmptyBox(amL(en, "Tidak ada aplikasi yang cocok.", "No matching apps."))
                    }
                } else {
                    itemsIndexed(
                        items = filtered,
                        key = { _, it -> it.packageName }
                    ) { idx, app ->
                        val checked = app.packageName in selectedPkgs
                        AmGroupItemSurface(index = idx, lastIndex = filtered.lastIndex, dividerStartPadding = 64.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 60.dp)
                                    .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 48dp checkbox touch target
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = !isExporting, role = Role.Checkbox) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedPkgs = if (checked) selectedPkgs - app.packageName else selectedPkgs + app.packageName
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (checked) cs.primary else Color.Transparent)
                                            .border(
                                                width = 1.8.dp,
                                                color = if (checked) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.72f),
                                                shape = RoundedCornerShape(7.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (checked) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = amL(en, "Terpilih", "Selected"),
                                                tint = cs.onPrimary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }

                                // Row tap opens Detail cadangan APK overlay
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(role = Role.Button) { detailPkg = app.packageName }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                                ) {
                                    AmAppAvatar(packageName = app.packageName, size = 34.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = app.label,
                                                color = cs.onSurface,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (app.isSplit) {
                                                AmPill(text = ".apks", tone = AmTone.PRIMARY)
                                            }
                                        }
                                        Text(
                                            text = "v${app.versionName} · ${app.abi} · ${formatApkSize(app.apkSizeBytes)}",
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.4.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky bottom action bar
        Surface(
            color = if (isDark) cs.surfaceContainerLow else cs.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                HorizontalDivider(
                    color = cs.outlineVariant.copy(alpha = 0.42f),
                    thickness = 0.6.dp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            selectedPkgs = if (selectedPkgs.isNotEmpty()) emptySet() else filtered.map { it.packageName }.toSet()
                        },
                        enabled = !isExporting && filtered.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (selectedPkgs.isNotEmpty()) amL(en, "Batal pilih", "Clear") else amL(en, "Pilih semua", "Select all"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { startExport(selectedApps, clearSelectionOnDone = true) },
                        enabled = selectedApps.isNotEmpty() && !isExporting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = amL(
                                en,
                                "Simpan ${selectedApps.size} (${formatApkButtonMb(totalSelectedBytes)})",
                                "Export ${selectedApps.size} (${formatApkButtonMb(totalSelectedBytes)})"
                            ),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    // Detail cadangan APK overlay
    detailApp?.let { app ->
        LynxFullScreenOverlay(
            title = app.label,
            subtitle = amL(en, "Detail cadangan APK", "APK backup detail"),
            showBackArrow = true,
            scrollableBody = true,
            onDismiss = { detailPkg = null },
            bottomBar = {
                if (isExporting && exportProgress != null) {
                    val p = exportProgress!!
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = amL(en, "Menyimpan ${p.currentAppLabel.ifBlank { app.label }}…", "Saving ${p.currentAppLabel.ifBlank { app.label }}…"),
                            color = cs.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LynxSmoothProgressBar(progress = p.fraction, height = 5.dp)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { detailPkg = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(0.9f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(amL(en, "Tutup", "Close"))
                        }
                        Button(
                            onClick = {
                                detailPkg = null
                                startExport(listOf(app), clearSelectionOnDone = false)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = amL(en, "Ekspor ke Download", "Export to Download"),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmAppSummaryCard(
                    pkg = app.packageName,
                    label = app.label,
                    isProtected = app.isCoreProtected,
                    en = en,
                    iconSize = 42.dp
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        AmKvRow(amL(en, "Versi", "Version"), app.versionName)
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow("Target SDK", "API ${app.targetSdk}")
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow("ABI", app.abi)
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow(
                            amL(en, "Format ekspor", "Export format"),
                            if (app.isSplit) "Split (.apks)" else amL(en, "APK tunggal", "Single APK")
                        )
                        SettingsInsetDivider(fullWidth = true)
                        AmKvRow(amL(en, "Ukuran perkiraan", "Est. size"), formatApkSize(app.apkSizeBytes))
                    }
                }
                Text(
                    text = amL(
                        en,
                        "Untuk izin lengkap, tanda tangan, dan manifest, buka App Inspector di tab Info Perangkat.",
                        "For full permissions, signatures, and manifest, open App Inspector in Device Info."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }
}
