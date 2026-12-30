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
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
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

internal fun formatApkSize(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

internal fun formatApkButtonMb(bytes: Long): String {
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
internal fun rememberDelayedLoading(isLoading: Boolean, isEmpty: Boolean, delayMs: Long = 180L): Boolean {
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
internal fun PreloadAppIcons(packages: List<String>) {
    val context = LocalContext.current
    val key = remember(packages) { packages.take(36) }
    LaunchedEffect(key) {
        if (key.isNotEmpty()) {
            AppIconLoader.preload(context, key)
        }
    }
}

@Composable
internal fun AmRefreshIconButton(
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
internal fun AmBanner(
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
internal fun AmPill(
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
internal fun AmAppAvatar(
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
internal fun AmSearchBar(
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
internal fun <T> AmChipStrip(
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
internal fun AmEmptyBox(text: String, modifier: Modifier = Modifier) {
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
internal fun AmLoadingPlaceholder(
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
internal fun AmKvRow(label: String, value: String) {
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
internal fun AmAppSummaryCard(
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
internal fun AmGroupItemSurface(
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

@Composable
internal fun AmMetricTile(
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
