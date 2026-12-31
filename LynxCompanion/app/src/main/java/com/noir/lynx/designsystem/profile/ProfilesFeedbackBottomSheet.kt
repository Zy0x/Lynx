package com.noir.lynx.designsystem.profile

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.ModeFeedbackCatalog
import com.noir.lynx.data.ModeToastData
import com.noir.lynx.data.ToastType
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.service.LynxToastOverlayService
import com.noir.lynx.service.showReliableSystemToast
import com.noir.lynx.service.showStatusBarNotification
import com.noir.lynx.ui.JewelToastPill
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.setModeFeedbackDualMorph
import com.noir.lynx.ui.setModeFeedbackStyle
import kotlinx.coroutines.delay

/**
 * ProfilesFeedbackBottomSheet — Material Design 3 ModalBottomSheet for Notification & Feedback Style.
 * Renders un-dimmed floating capsule previews via top-level Popup above sheet/scrim, supports live
 * Android Toast & Status Bar notification dispatch, and guards required runtime permissions.
 */
@Composable
fun ProfilesFeedbackBottomSheet(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val activeStyle = ModeFeedbackCatalog.normalizeStyle(uiState.modeFeedbackStyle)
    val isOverlayStyle = ModeFeedbackCatalog.isOverlayStyle(activeStyle)

    var previewToast by remember { mutableStateOf<ModeToastData?>(null) }
    var previewIsBottom by remember { mutableStateOf(false) }
    var bottomOverlayActive by remember { mutableStateOf(false) }
    var sampleIndex by remember { mutableIntStateOf(0) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotifPerm by remember { mutableStateOf(hasPostNotificationPermission(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPerm = Settings.canDrawOverlays(context)
                hasNotifPerm = hasPostNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPerm = granted || hasPostNotificationPermission(context)
        if (granted) {
            showStatusBarNotification(context, "balance", "")
            statusNotice = "Izin aktif — contoh notifikasi dikirim ke bilah status"
        }
    }

    LaunchedEffect(previewToast?.timestamp) {
        if (previewToast != null) {
            delay(2400L)
            previewToast = null
        }
    }

    LaunchedEffect(bottomOverlayActive) {
        if (bottomOverlayActive) {
            delay(2500L)
            bottomOverlayActive = false
        }
    }

    LaunchedEffect(statusNotice) {
        if (statusNotice != null) {
            delay(2800L)
            statusNotice = null
        }
    }

    val dispatchPreview: (String, String, String, Long) -> Unit = { styleKey, modeId, reasonArg, accentHex ->
        val norm = ModeFeedbackCatalog.normalizeStyle(styleKey)
        hasOverlayPerm = Settings.canDrawOverlays(context)
        hasNotifPerm = hasPostNotificationPermission(context)
        viewModel.dismissModeFeedback()
        val (capLabel, capTag) = ModeFeedbackCatalog.resolveCapsuleLabelAndTag(modeId, reasonArg)

        when (norm) {
            ModeFeedbackCatalog.STYLE_JEWEL_TOP,
            ModeFeedbackCatalog.STYLE_JEWEL_BOTTOM -> {
                statusNotice = null
                previewIsBottom = norm == ModeFeedbackCatalog.STYLE_JEWEL_BOTTOM
                if (hasOverlayPerm) {
                    previewToast = null
                    bottomOverlayActive = previewIsBottom
                    val overlayIntent = Intent(context, LynxToastOverlayService::class.java).apply {
                        action = LynxToastOverlayService.ACTION_SHOW
                        putExtra(LynxToastOverlayService.EXTRA_PROFILE, modeId)
                        putExtra(LynxToastOverlayService.EXTRA_STYLE, norm)
                        putExtra(LynxToastOverlayService.EXTRA_REASON, reasonArg)
                    }
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            context.startForegroundService(overlayIntent)
                        } else {
                            context.startService(overlayIntent)
                        }
                    }.onFailure {
                        bottomOverlayActive = false
                        previewToast = ModeToastData(
                            modeId = modeId,
                            modeLabel = capLabel,
                            accentColorHex = accentHex,
                            statusTag = capTag,
                            type = ToastType.MODE,
                            timestamp = System.currentTimeMillis(),
                        )
                    }
                } else {
                    bottomOverlayActive = false
                    previewToast = ModeToastData(
                        modeId = modeId,
                        modeLabel = capLabel,
                        accentColorHex = accentHex,
                        statusTag = capTag,
                        type = ToastType.MODE,
                        timestamp = System.currentTimeMillis(),
                    )
                }
            }
            ModeFeedbackCatalog.STYLE_SYSTEM_TOAST -> {
                previewToast = null
                bottomOverlayActive = false
                statusNotice = null
                showReliableSystemToast(context, modeId, reasonArg)
            }
            ModeFeedbackCatalog.STYLE_STATUS_BAR -> {
                previewToast = null
                bottomOverlayActive = false
                val posted = showStatusBarNotification(context, modeId, reasonArg)
                val shortName = ModeFeedbackCatalog.resolveProfileShortName(modeId)
                statusNotice = if (posted) {
                    "Notifikasi 'Mode $shortName Aktif' dikirim ke bilah status"
                } else {
                    "Aktifkan izin notifikasi agar bilah status dapat ditampilkan"
                }
            }
            else -> {
                previewToast = null
                bottomOverlayActive = false
                statusNotice = "Mode hening aktif — tanpa pop-up atau notifikasi"
            }
        }
    }

    LynxModalBottomSheet(
        title = "Gaya Notifikasi & Umpan Balik",
        subtitle = "Pilih indikator saat profil performa beralih",
        onDismiss = onDismiss,
    ) {
        // Inline fallback preview when SYSTEM_ALERT_WINDOW overlay permission is not granted
        androidx.compose.animation.AnimatedVisibility(
            visible = previewToast != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            previewToast?.let { toast ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    JewelToastPill(
                        toastData = toast,
                        onDismiss = { previewToast = null },
                        isCompactMini = previewIsBottom,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeFeedbackCatalog.options.forEach { option ->
                val isSelected = activeStyle == option.key
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setModeFeedbackStyle(context, option.key)
                        dispatchPreview(option.key, "balance", "", 0xFF00A3FFL)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        if (isSelected) 1.dp else 0.6.dp,
                        if (isSelected) accent.copy(alpha = 0.45f) else BorderSubtle,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = option.title,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                )
                                if (option.isDefault) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        border = BorderStroke(0.5.dp, BorderSubtle),
                                    ) {
                                        Text(
                                            text = "Default",
                                            color = TextSecondary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = option.description,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.5.sp,
                            )
                        }

                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = accent,
                                unselectedColor = TextSecondary,
                            ),
                        )
                    }
                }
            }
        }

        // Contextual Permission Guard Banners
        if (isOverlayStyle && !hasOverlayPerm) {
            Spacer(Modifier.height(10.dp))
            FeedbackPermissionBanner(
                message = "Izin 'Tampil di Atas Aplikasi Lain' diperlukan agar kapsul melayang tampil saat bermain game.",
                actionLabel = "Izinkan Overlay",
                onAction = {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    runCatching { context.startActivity(intent) }
                },
            )
        } else if (activeStyle == ModeFeedbackCatalog.STYLE_STATUS_BAR && !hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Spacer(Modifier.height(10.dp))
            FeedbackPermissionBanner(
                message = "Izin notifikasi Android 13+ diperlukan agar notifikasi Status Bar tampil saat otomasi aktif.",
                actionLabel = "Izinkan Notifikasi",
                onAction = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            )
        }

        if (activeStyle != ModeFeedbackCatalog.STYLE_DISABLED) {
            HorizontalDivider(
                color = BorderSubtle,
                thickness = 0.8.dp,
                modifier = Modifier.padding(vertical = 14.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = ModeFeedbackCatalog.MORPH_SWITCH_TITLE,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ModeFeedbackCatalog.MORPH_SWITCH_SUBTITLE,
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp,
                    )
                }
                Switch(
                    checked = uiState.modeFeedbackDualMorph,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setModeFeedbackDualMorph(context, it)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        uncheckedBorderColor = BorderSubtle,
                    ),
                )
            }
        }

        statusNotice?.let { notice ->
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.6.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = notice,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        val canTest = activeStyle != ModeFeedbackCatalog.STYLE_DISABLED
        val testButtonAlpha = if (bottomOverlayActive) 0.14f else 1f
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val sampleModes = listOf(
                    Triple("performance", "Mobile Legends", 0xFFFF9100L),
                    Triple("extreme", "Genshin Impact", 0xFFFF3D00L),
                    Triple("balance", "", 0xFF00A3FFL),
                    Triple("powersave", "", 0xFF00E676L),
                )
                val sample = sampleModes[sampleIndex % sampleModes.size]
                sampleIndex++
                dispatchPreview(activeStyle, sample.first, sample.second, sample.third)
            },
            enabled = canTest,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContentColor = TextTertiary,
            ),
            border = BorderStroke(
                0.8.dp,
                if (canTest) accent.copy(alpha = 0.40f) else BorderSubtle,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .graphicsLayer { alpha = testButtonAlpha },
        ) {
            Icon(
                imageVector = if (canTest) Icons.Default.PlayArrow else Icons.Default.NotificationsOff,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = ModeFeedbackCatalog.testButtonLabel(activeStyle),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun FeedbackPermissionBanner(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SemanticWarn.copy(alpha = 0.12f),
        border = BorderStroke(0.7.dp, SemanticWarn.copy(alpha = 0.38f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = SemanticWarn,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                color = TextPrimary,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Text(
                    text = actionLabel,
                    color = SemanticWarn,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private fun hasPostNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
